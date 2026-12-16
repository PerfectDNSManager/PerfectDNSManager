package app.perfectdnsmanager.service

import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.ProfileValidation
import app.perfectdnsmanager.util.TlsTrust
import app.perfectdnsmanager.data.DnsType
import okhttp3.HttpUrl.Companion.toHttpUrl
import tech.kwik.core.QuicClientConnection
import tech.kwik.flupke.impl.Http3ClientConnectionImpl
import tech.kwik.flupke.httpclient.HttpRequest
import tech.kwik.flupke.httpclient.HttpResponse
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.*
import java9.util.concurrent.CompletableFuture
import java9.util.concurrent.CompletionStage
import java.util.concurrent.locks.ReentrantLock

/** Strict HTTP/3 (ALPN h3), without an HTTP/2 fallback disguised as DoH3. */
class DoH3Client(private val vpn: DnsVpnService? = null) : AutoCloseable {
    private data class Entry(val origin: String, val quic: QuicClientConnection, val http: Http3ClientConnectionImpl)
    private val lock = ReentrantLock()
    private val lifecycle = Any()
    @Volatile private var closed = false
    @Volatile private var entry: Entry? = null
    private val controls = ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        ThreadFactory { r -> Thread(r, "DoH3-control").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())
    private val requests = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, ArrayBlockingQueue(1),
        ThreadFactory { r -> Thread(r, "DoH3-request").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())

    // Separate from the request waiting on the response and long-lived control streams.
    private val bodies = ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, ArrayBlockingQueue(1),
        ThreadFactory { r -> Thread(r, "DoH3-body").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()
    ).apply { allowCoreThreadTimeOut(true) }

    private val deadlines = ScheduledThreadPoolExecutor(1,
        ThreadFactory { r -> Thread(r, "DoH3-deadline").apply { isDaemon = true } }).apply { removeOnCancelPolicy = true }

    init {
        Http3ClientConnectionImpl.DEFAULT_MAX_RECEIVED_HEADER_SIZE = 16384
        Http3ClientConnectionImpl.MAX_RECEIVED_DATA_SIZE = DnsMessages.MAX_BYTES.toLong()
    }

    fun query(query: ByteArray, endpoint: String): ByteArray? {
        if (closed || query.size !in 12..DnsMessages.MAX_BYTES || !ProfileValidation.isValidPrimary(DnsType.DOH3, endpoint)) return null
        val acquired = try { lock.tryLock(8, TimeUnit.SECONDS) }
            catch (_: InterruptedException) { Thread.currentThread().interrupt(); return null }
        if (!acquired) return null
        var task: Future<HttpResponse<ByteArray>>? = null
        var deadline: ScheduledFuture<*>? = null
        try {
            if (closed) return null
            val url = ("https://" + endpoint.substringAfter("://")).toHttpUrl()
            val origin = "${url.host}:${url.port}"
            var active = entry?.takeIf { it.origin == origin && it.quic.isConnected }
            if (active == null) {
                entry?.quic?.close(); entry = null
                if (vpn != null) {
                    val address = vpn.resolveForEncryptedDns(url.host).firstOrNull { it.address.size == 4 } ?: return null
                    vpn.registerLocalDns(url.host, address.address)
                } else InetAddress.getByName(url.host)
                val quic = QuicClientConnection.newBuilder()
                    // P-256 is available on API 21; advertising X25519 can crash agent15 on a TLS retry.
                    .supportedGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .preferredGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .uri(URI("https://$origin"))
                    .applicationProtocol("h3")
                    .defaultStreamReceiveBufferSize(16384L)
                    .connectTimeout(Duration.ofSeconds(5)).maxIdleTimeout(Duration.ofSeconds(20))
                    .maxOpenPeerInitiatedUnidirectionalStreams(3).maxOpenPeerInitiatedBidirectionalStreams(0)
                    .customTrustManager(TlsTrust.forHost(url.host))
                    .socketFactory { _ -> DatagramSocket().also { socket ->
                        if (vpn != null && !vpn.protect(socket)) { socket.close(); error("DNS socket protection failed") }
                    } }.build()
                val fresh = Entry(origin, quic, Http3ClientConnectionImpl(quic, false, controls, bodies))
                synchronized(lifecycle) {
                    if (closed) { quic.close(); return null }
                    entry = fresh
                }
                deadline = deadlines.schedule({ runCatching { quic.close() } }, 8, TimeUnit.SECONDS)
                fresh.http.connect()
                active = fresh
            }
            if (deadline == null) {
                val boundedConnection = active.quic
                deadline = deadlines.schedule({ runCatching { boundedConnection.close() } }, 8, TimeUnit.SECONDS)
            }
            val wire = query.copyOf().also { it[0] = 0; it[1] = 0 }
            val encoded = android.util.Base64.encodeToString(wire, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
            val uri = URI(url.newBuilder().setQueryParameter("dns", encoded).build().toString())
            val request = HttpRequest.newBuilder().uri(uri).header("accept", "application/dns-message")
                .timeout(Duration.ofSeconds(8)).build()
            val connection = active.http
            task = requests.submit<HttpResponse<ByteArray>> { connection.send(request, HttpResponse.BodyHandler { BoundedBody() }) }
            val response = task.get(8, TimeUnit.SECONDS)
            val contentType = response.headers().map().entries.firstOrNull { it.key.equals("content-type", true) }
                ?.value?.firstOrNull()?.substringBefore(';')?.trim()
            val body = response.body()
            if (response.statusCode() != 200 || !"application/dns-message".equals(contentType, ignoreCase = true) || !DnsMessages.matches(wire, body)) return null
            return body.also { it[0] = query[0]; it[1] = query[1] }
        } catch (error: Exception) {
            android.util.Log.w("DoH3Client", "HTTP/3 DNS failed: ${error.javaClass.simpleName}")
            if (error is InterruptedException) Thread.currentThread().interrupt()
            task?.cancel(true)
            requests.purge()
            runCatching { entry?.quic?.close() }; entry = null
            return null
        } finally { deadline?.cancel(false); lock.unlock() }
    }

    override fun close() {
        synchronized(lifecycle) {
            closed = true
            runCatching { entry?.quic?.close() }; entry = null
        }
        requests.shutdownNow(); bodies.shutdownNow(); controls.shutdownNow(); deadlines.shutdownNow()
    }

    private class BoundedBody : HttpResponse.BodySubscriber<ByteArray> {
        private val result = CompletableFuture<ByteArray>()
        private val bytes = java.io.ByteArrayOutputStream()
        private lateinit var subscription: Flow.Subscription
        override fun getBody(): CompletionStage<ByteArray> = result
        override fun onSubscribe(value: Flow.Subscription) { subscription = value; value.request(Long.MAX_VALUE) }
        override fun onNext(items: List<ByteBuffer>) {
            if (result.isDone) return
            for (item in items) {
                if (bytes.size() + item.remaining() > DnsMessages.MAX_BYTES) {
                    result.completeExceptionally(java.io.IOException("DNS response too large")); subscription.cancel(); return
                }
                val chunk = ByteArray(item.remaining()); item.get(chunk); bytes.write(chunk)
            }
        }
        override fun onError(error: Throwable) { result.completeExceptionally(error) }
        override fun onComplete() { result.complete(bytes.toByteArray()) }
    }
}
