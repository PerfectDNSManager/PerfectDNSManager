package app.perfectdnsmanager.util

import android.util.Log
import app.perfectdnsmanager.data.BenchmarkProfiles
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.service.DnsVpnService
import app.perfectdnsmanager.service.DoH3Client
import app.perfectdnsmanager.service.routeTo
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import java.net.InetAddress

object DnsTester {

    private const val TAG = "DnsTester"

    data class DnsResult(val ip: String, val isBlocked: Boolean)

    private val rng = java.security.SecureRandom()
    fun execute(server: String, domain: String): DnsResult? = try {
        DnsWire.resolveA(InetAddress.getByName(server), domain, 5000)?.hostAddress?.let {
            DnsResult(it, it.startsWith("127.") || it == "0.0.0.0" || it == "54.246.190.12")
        }
    } catch (_: Exception) { null }

    private fun buildQuery(domain: String): ByteArray = DnsWire.buildQuery(domain, rng.nextInt(65536))

    private fun prepareProbe(socket: java.net.DatagramSocket): Boolean =
        DnsVpnService.instance?.protect(socket) ?: true

    // UDP connect selects a route without transmitting a packet. Do this on the
    // worker and outside our own TUN, even when it has a synthetic IPv6 route.
    fun hasRoute(address: String): Boolean = try {
        java.net.DatagramSocket().use { socket ->
            if (!prepareProbe(socket)) return false
            socket.connect(java.net.InetSocketAddress(InetAddress.getByName(address), 53))
            socket.isConnected && !socket.localAddress.isAnyLocalAddress
        }
    } catch (_: Exception) { false }

    fun measureLatency(server: String, domain: String = "google.com"): Long? = try {
        val query = buildQuery(domain)
        val start = System.nanoTime()
        val result = DnsWire.exchange(InetAddress.getByName(server), query, 2500, ::prepareProbe)
        if (isSuccessfulProbe(query, result, domain)) (System.nanoTime() - start) / 1_000_000 else null
    } catch (_: Exception) { null }

    /** Client HTTP réutilisable pour les tests DoH (évite le coût TCP+TLS à chaque test) */
    private val dohClient: OkHttpClient by lazy {
        Http.withTimeouts(connectSec = 5, readSec = 5, writeSec = 5)
    }

    // A valid SERVFAIL/REFUSED is meaningful in the VPN but must never win a benchmark.
    internal fun isSuccessfulProbe(query: ByteArray, response: ByteArray?, domain: String): Boolean =
        response != null && DnsMessages.matches(query, response) &&
            DnsWire.parseAnswerIp(response, response.size, expectedHost = domain) != null

    /** Two requests per target. Reuse a connection only within the same pair.
     * If setup failed, the second attempt starts a new session and counts as a retry. */
    internal fun benchmark(target: BenchmarkProfiles.Target, cancelled: () -> Boolean): DnsTimings {
        val endpoint = target.address
        val domain = "google.com"
        val route = QuicProbe(target.allowIpv6)
        val dot = if (target.profile.type == DnsType.DOT) {
            dotProbe(endpoint, target.allowIpv6, target.profile.isCustom)
        } else null
        fun attempt(again: () -> Boolean): DnsTimings = when (target.profile.type) {
            DnsType.DOH -> {
                val pool = okhttp3.ConnectionPool(1, 10, TimeUnit.SECONDS)
                val client = dohClient.newBuilder().connectionPool(pool).build()
                try {
                    DnsTimings.sample(again) { measureDohLatency(endpoint, domain, client) }
                } finally { pool.evictAll() }
            }
            DnsType.DOH3 -> measureDoh3(endpoint, domain, route, again)
            DnsType.DOQ -> measureDoq(endpoint, domain, route, again)
            DnsType.DOT -> measureDot(endpoint, domain, checkNotNull(dot)::select, again)
            DnsType.DEFAULT -> DnsTimings.sample(again) { measureLatency(endpoint, domain) }
            DnsType.UNBOUND -> DnsTimings.failed
        }
        val measurements = attempt { !cancelled() }
        if (measurements.first != null || cancelled()) return measurements
        return DnsTimings(null, attempt { false }.first)
    }

    internal fun measureDoh3(url: String, domain: String, route: QuicProbe = QuicProbe(), again: () -> Boolean): DnsTimings =
        DoH3Client(probe = route).use { client ->
            DnsTimings.sample(again) {
                val query = buildQuery(domain)
                val start = System.nanoTime()
                val response = client.query(query, url)
                if (isSuccessfulProbe(query, response, domain)) (System.nanoTime() - start) / 1_000_000 else null
            }
        }

    fun measureDohLatency(url: String, domain: String = "google.com", client: OkHttpClient = dohClient): Long? {
        return try {
            val query = buildQuery(domain)
            val start = System.nanoTime()
            val response = DohTransport.exchange(client, url, query)
            if (isSuccessfulProbe(query, response, domain)) (System.nanoTime() - start) / 1_000_000 else null
        } catch (e: Exception) {
            Log.w(TAG, "DoH latency test failed for ${redactDnsUrl(url)} (${e.javaClass.simpleName})")
            null
        }
    }

    internal fun measureDoq(
        url: String, domain: String, route: QuicProbe = QuicProbe(), again: () -> Boolean
    ): DnsTimings {
        return try {
            if (!ProfileValidation.isValidPrimary(DnsType.DOQ, url)) return DnsTimings.failed
            var start = System.nanoTime()
            val uri = java.net.URI(ProfileValidation.normalizeEndpoint(url))
            val host = uri.host
            val port = if (uri.port > 0) uri.port else 853

            val address = route.select(host) ?: return DnsTimings.failed

            val queryBytes = buildQuery(domain)

            // Mettre l'ID à 0 (RFC 9250)
            queryBytes[0] = 0; queryBytes[1] = 0

            val conn = tech.kwik.core.QuicClientConnection.newBuilder()
                    // P-256 is available on API 21; advertising X25519 can crash agent15 on a TLS retry.
                    .supportedGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .preferredGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                .uri(java.net.URI("https://$host:$port"))
                .routeTo(address)
                .socketFactory { peer ->
                    check(peer == address)
                    java.net.DatagramSocket().also { if (!prepareProbe(it)) { it.close(); error("DNS socket protection failed") } }
                }
                .applicationProtocol("doq")
                .connectTimeout(java.time.Duration.ofMillis(5000))
                .maxIdleTimeout(java.time.Duration.ofSeconds(5)) // évite un read qui gèle le speedtest
                // Le certificat est VALIDÉ, comme dans DoQClient : ces latences
                // alimentent le classement sur lequel l'utilisateur choisit son
                // résolveur, donc un MITM ne doit pas pouvoir peser dessus.
                .customTrustManager(TlsTrust.forHost(host))
                .build()

            val timer = java.util.Timer(true)
            try {
                DnsTimings.sample(again) {
                    val deadline = object : java.util.TimerTask() {
                        override fun run() { runCatching { conn.close() } }
                    }
                    timer.schedule(deadline, 10_000L)
                    try {
                        if (!conn.isConnected) conn.connect()
                        val stream = conn.createStream(true)
                        DoqRequest.send(conn, stream, queryBytes)
                        val response = DnsMessages.readFrame(stream.inputStream)
                        val elapsed = (System.nanoTime() - start) / 1_000_000
                        if (isSuccessfulProbe(queryBytes, response, domain)) elapsed else null
                    } finally {
                        deadline.cancel()
                        start = System.nanoTime()
                    }
                }
            } finally {
                timer.cancel()
                runCatching { conn.close() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "DoQ latency test failed for ${redactDnsUrl(url)} (${e.javaClass.simpleName})")
            DnsTimings.failed
        }
    }

    // Bootstrap a preset on the same underlying network as its protected socket.
    // Keep personal hostnames on the user's chosen resolver.
    private fun dotProbe(host: String, allowIpv6: Boolean, custom: Boolean) = DotProbe(
        allowIpv6,
        physical = {
            if (custom) emptyList()
            else DnsVpnService.instance?.let { PhysicalDnsBootstrap.lookup(it, host) }.orEmpty()
        },
        system = { InetAddress.getAllByName(host).toList() }
    )

    internal fun measureDot(
        hostname: String, domain: String,
        address: () -> InetAddress? = dotProbe(hostname, allowIpv6 = true, custom = false)::select,
        again: () -> Boolean
    ): DnsTimings {
        return try {
            val sslFactory = DnsTls.socketFactory
            var start = System.nanoTime()
            java.net.Socket().use { raw ->
                val peer = address() ?: return DnsTimings.failed
                DnsVpnService.instance?.let { vpn ->
                    // A fresh Socket needs a file descriptor before protect() on older Android.
                    raw.bind(java.net.InetSocketAddress(0))
                    if (!vpn.protect(raw)) throw java.io.IOException("Cannot protect DoT probe socket")
                }
                raw.connect(java.net.InetSocketAddress(peer, 853), 5000)
                (sslFactory.createSocket(raw, hostname, 853, true) as javax.net.ssl.SSLSocket).use { socket ->
                    socket.soTimeout = 5000
                    TlsTrust.enableHostnameVerification(socket)
                    socket.startHandshake()
                    require(TlsTrust.hostnameMatches(socket.session.peerCertificates[0] as java.security.cert.X509Certificate, hostname)) { "TLS hostname mismatch" }
                    val output = java.io.DataOutputStream(socket.outputStream)
                    DnsTimings.sample(again) {
                        val query = buildQuery(domain)
                        output.writeShort(query.size)
                        output.write(query)
                        output.flush()
                        val response = DnsMessages.readFrame(socket.inputStream)
                        val elapsed = (System.nanoTime() - start) / 1_000_000
                        start = System.nanoTime()
                        if (isSuccessfulProbe(query, response, domain)) elapsed else null
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "DoT latency test failed for ${redactDnsUrl(hostname)} (${e.javaClass.simpleName})")
            DnsTimings.failed
        }
    }
}
