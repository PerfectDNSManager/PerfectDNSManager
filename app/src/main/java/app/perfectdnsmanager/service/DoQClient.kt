package app.perfectdnsmanager.service

import android.util.Log
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DoqRequest
import app.perfectdnsmanager.util.TlsTrust
import tech.kwik.core.QuicClientConnection
import tech.kwik.core.QuicStream
import tech.kwik.core.StreamClosedException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * Client DNS over QUIC (DoQ, RFC 9250)
 *
 * - Pool de connexions QUIC persistantes (1 par endpoint)
 * - Format wire DoQ : 2 octets longueur + message DNS avec ID=0
 * - Chaque requête = 1 stream QUIC bidirectionnel
 * - Restauration du transaction ID original dans la réponse
 * - Timeout 5s, reconnexion auto si connexion morte
 */
class DoQClient(private val vpnService: DnsVpnService) {

    companion object {
        private const val T = "DoQClient"
        private const val DEFAULT_PORT = 853
        private const val MAX_IDLE_MS = 15_000L      // ferme une connexion QUIC oisive
        private const val QUERY_TIMEOUT_MS = 5000L   // deadline par requête (watchdog)
    }

    private class Session(val connection: QuicClientConnection, val address: InetAddress) {
        var users = 0 // lifecycleLock
    }
    private val connections = ConcurrentHashMap<String, Session>()
    private val inUse = mutableSetOf<Session>()
    private val connLocks = ConcurrentHashMap<String, java.util.concurrent.locks.ReentrantLock>()
    private val lifecycleLock = Any()
    @Volatile private var closed = false
    /** Watchdog : ferme un stream/conn bloqué en lecture (kwik n'a pas de read-timeout). */
    private val watchdog = java.util.concurrent.ScheduledThreadPoolExecutor(1, java.util.concurrent.ThreadFactory { r ->
        Thread(r, "DoQWatchdog").apply { isDaemon = true }
    }).apply { removeOnCancelPolicy = true }

    /** Masque le label gauche du hostname (souvent l'ID de compte NextDNS/ControlD). */
    private fun redactHost(h: String): String {
        val dot = h.indexOf('.')
        return if (dot > 0) "***" + h.substring(dot) else "***"
    }

    /**
     * Envoie une requête DNS via QUIC (DoQ).
     * @param dnsPayload le message DNS brut (avec transaction ID original)
     * @param quicUrl URL au format quic://host[:port][/path]
     * @return la réponse DNS brute (avec transaction ID restauré), ou null si erreur
     */
    fun query(dnsPayload: ByteArray, quicUrl: String, received: Long = System.nanoTime()): ByteArray? {
        if (closed || dnsPayload.size !in 12..DnsMessages.MAX_BYTES) return null
        val uri = try { URI(app.perfectdnsmanager.util.ProfileValidation.normalizeEndpoint(quicUrl)) } catch (_: Exception) { return null }
        if (!app.perfectdnsmanager.util.ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.DOQ, quicUrl)) return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else DEFAULT_PORT
        val key = "$host:$port"

        val originalId = ((dnsPayload[0].toInt() and 0xFF) shl 8) or (dnsPayload[1].toInt() and 0xFF)
        val doqPayload = dnsPayload.copyOf().also { it[0] = 0; it[1] = 0 } // ID=0 (RFC 9250)
        val attempts = QuicAttempts(received)
        var failed: InetAddress? = null
        return retryClosedDoqStream(doqPayload) {
            val session = acquire(key, host, port, attempts, failed) ?: return null
            try {
                exchange(key, session, doqPayload, originalId, attempts.remainingMs(QUERY_TIMEOUT_MS))
            } catch (e: StreamClosedException) {
                failed = session.address
                throw e
            } finally {
                // A failed stream retires this session for new lookups. Leave the other
                // answers in flight alone and close only after the last user has left.
                val retire = synchronized(lifecycleLock) {
                    if (--session.users == 0) inUse.remove(session) && connections[key] !== session
                    else false
                }
                if (retire) runCatching { session.connection.close() }
            }
        }
    }

    private fun exchange(
        key: String, session: Session, doqPayload: ByteArray, originalId: Int, timeoutMs: Long
    ): ByteArray? {
        if (timeoutMs == 0L) return null
        val conn = session.connection
        // Watchdog ARMÉ AVANT createStream : createStream(true) de kwik attend jusqu'à
        // ~10000 jours sur le crédit de streams (vérifié en décompil) → un serveur qui
        // n'accorde pas de crédit bloquerait à l'infini. Le conn.close() du watchdog
        // débloque createStream ET un read bloqué. `done` + remove par IDENTITÉ :
        // ne jamais tuer la connexion FRAÎCHE (re)créée par un autre thread.
        val stream = java.util.concurrent.atomic.AtomicReference<QuicStream?>()
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val wd = try { watchdog.schedule({
            if (!done.compareAndSet(false, true)) return@schedule
            val current = stream.get()
            connections.remove(key, session)
            // A stream still waiting for credit can only be released by closing the connection.
            if (current == null) runCatching { conn.close() }
            else {
                runCatching { current.abortReading(0x3) }.onFailure { runCatching { conn.close() } }
                runCatching { current.resetStream(0x3) }
            }
        }, timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: java.util.concurrent.RejectedExecutionException) { return null }

        return try {
            val s = conn.createStream(true); stream.set(s)
            DoqRequest.send(conn, s, doqPayload)
            val dnsResp = DnsMessages.readFrame(s.inputStream)
            if (!done.compareAndSet(false, true)) return null
            require(DnsMessages.matches(doqPayload, dnsResp)) { "Invalid DNS response" }
            dnsResp[0] = (originalId shr 8).toByte(); dnsResp[1] = originalId.toByte()
            dnsResp
        } catch (e: Exception) {
            if (closed) return null
            Log.w(T, "DoQ query err: ${e.javaClass.simpleName}") // pas de $message (peut contenir l'URL/ID compte)
            connections.remove(key, session)
            if (e is StreamClosedException) throw e
            null
        } finally {
            done.set(true)
            wd.cancel(false)
            try { stream.get()?.inputStream?.close() } catch (_: Exception) {}
        }
    }

    private fun acquire(
        key: String, host: String, port: Int, attempts: QuicAttempts, failed: InetAddress?
    ): Session? {
        repeat(2) {
            val session = getOrCreateConnection(key, host, port, attempts, failed) ?: return null
            synchronized(lifecycleLock) {
                if (closed) return null
                if (connections[key] === session) {
                    session.users++
                    inUse.add(session)
                    return session
                }
            }
        }
        return null
    }

    private fun getOrCreateConnection(
        key: String, host: String, port: Int, attempts: QuicAttempts, failed: InetAddress?
    ): Session? {
        if (closed) return null
        connections[key]?.takeIf { it.connection.isConnected }?.let { return it }
        val lock = connLocks.computeIfAbsent(key) { java.util.concurrent.locks.ReentrantLock() }
        if (!lock.tryLock(attempts.remainingMs(16_000), java.util.concurrent.TimeUnit.MILLISECONDS)) return null
        try {
            if (closed) return null
            connections[key]?.let { previous ->
                if (previous.connection.isConnected) return previous
                if (connections.remove(key, previous)) runCatching { previous.connection.close() }
            }
            if (attempts.remainingMs(1) == 0L) return null
            val addresses = vpnService.quicAddresses(host, failed)
            return attempts.connect(addresses) { address, timeout ->
                if (closed) return@connect null
                val conn = QuicClientConnection.newBuilder()
                    .supportedGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .preferredGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .uri(URI("https://$host:$port"))
                    .routeTo(address)
                    .applicationProtocol("doq")
                    .connectTimeout(Duration.ofMillis(timeout))
                    .maxIdleTimeout(Duration.ofMillis(MAX_IDLE_MS))
                    .customTrustManager(TlsTrust.forHost(host))
                    .socketFactory { peer ->
                        check(peer == address)
                        DatagramSocket().also { if (!vpnService.protect(it)) { it.close(); error("Socket protection failed") } }
                    }
                    .build()
                var accepted = false
                try {
                    conn.connect()
                    check(conn.isConnected)
                    val session = Session(conn, address)
                    synchronized(lifecycleLock) {
                        if (closed) return@connect null
                        connections[key] = session
                        accepted = true
                    }
                    Log.i(T, "QUIC connecté (cert validé): ${redactHost(host)}:$port")
                    session
                } finally {
                    if (!accepted) runCatching { conn.close() }
                }
            }
        } catch (e: Exception) {
            Log.w(T, "DoQ connection failed: ${e.javaClass.simpleName}")
            return null
        } finally {
            lock.unlock()
        }
    }

    /** Ferme toutes les connexions QUIC */
    fun closeAll() {
        val toClose = synchronized(lifecycleLock) {
            closed = true
            (connections.values + inUse).toSet().also { connections.clear(); inUse.clear() }
        }
        for (session in toClose) runCatching { session.connection.close() }
        try { watchdog.shutdownNow() } catch (_: Exception) {}
        Log.i(T, "All QUIC connections closed")
    }
}

// A peer may close a QUIC stream between queries. Only replay ordinary DNS
// lookups, once, on a fresh connection to the same endpoint. Never replay UPDATE.
internal inline fun retryClosedDoqStream(query: ByteArray, exchange: () -> ByteArray?): ByteArray? {
    val started = System.nanoTime()
    return try {
        exchange()
    } catch (_: StreamClosedException) {
        if ((query[2].toInt() and 0xf8) != 0 || System.nanoTime() - started >= 5_000_000_000L) return null
        try { exchange() } catch (_: StreamClosedException) { null }
    }
}
