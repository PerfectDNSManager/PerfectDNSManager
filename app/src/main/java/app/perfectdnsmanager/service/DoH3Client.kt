package app.perfectdnsmanager.service

import app.perfectdnsmanager.util.QuicProbe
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
import java.net.URI
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.*
import java9.util.concurrent.CompletableFuture
import java9.util.concurrent.CompletionStage
import java.util.concurrent.locks.ReentrantLock

/** Strict HTTP/3 (ALPN h3), without an HTTP/2 fallback disguised as DoH3. */
class DoH3Client internal constructor(
    private val vpn: DnsVpnService? = null, private val singleEndpoint: String? = null,
    private val probe: QuicProbe? = null
) : AutoCloseable {
    // No origin replacement while a peer request is running. Low-RAM, legacy
    // and multi-origin callers retain the one-request memory budget.
    private val parallelism = if (singleEndpoint != null && android.os.Build.VERSION.SDK_INT >= 26) 2 else 1
    private val slots = Semaphore(parallelism, true)
    private var opening: QuicClientConnection? = null
    private data class Entry(val origin: String, val quic: QuicClientConnection, val http: Http3ClientConnectionImpl)
    private val lock = ReentrantLock()
    private val lifecycle = Any()
    @Volatile private var closed = false
    @Volatile private var entry: Entry? = null
    private val controls = ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        ThreadFactory { r -> Thread(r, "DoH3-control").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())
    private val requests = ThreadPoolExecutor(parallelism, parallelism, 30, TimeUnit.SECONDS, ArrayBlockingQueue(parallelism),
        ThreadFactory { r -> Thread(r, "DoH3-request").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }

    // Separate from the request waiting on the response and long-lived control streams.
    private val bodies = ThreadPoolExecutor(parallelism, parallelism, 30, TimeUnit.SECONDS, ArrayBlockingQueue(parallelism),
        ThreadFactory { r -> Thread(r, "DoH3-body").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()
    ).apply { allowCoreThreadTimeOut(true) }

    private val deadlines = ScheduledThreadPoolExecutor(1,
        ThreadFactory { r -> Thread(r, "DoH3-deadline").apply { isDaemon = true } }).apply { removeOnCancelPolicy = true }

    init {
        Http3ClientConnectionImpl.DEFAULT_MAX_RECEIVED_HEADER_SIZE = 16384
        Http3ClientConnectionImpl.MAX_RECEIVED_DATA_SIZE = DnsMessages.MAX_BYTES.toLong()
    }

    private fun acquire(url: okhttp3.HttpUrl, attempts: QuicAttempts): Entry? {
        val origin = "${url.host}:${url.port}"
        if (!lock.tryLock(attempts.remainingMs(16_000), TimeUnit.MILLISECONDS)) return null
        try {
            if (closed) return null
            entry?.let {
                if (it.origin == origin && it.quic.isConnected) return it
                discard(it)
            }
            if (attempts.remainingMs(1) == 0L) return null
            val addresses = when {
                vpn != null -> vpn.quicAddresses(url.host)
                probe != null -> listOfNotNull(probe.select(url.host))
                else -> QuicProbe().addresses(url.host)
            }
            return attempts.connect(addresses) { address, timeout ->
                if (closed) return@connect null
                val quic = QuicClientConnection.newBuilder()
                    .supportedGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .preferredGroups(listOf(tech.kwik.agent15.TlsConstants.NamedGroup.secp256r1))
                    .uri(URI("https://$origin"))
                    .routeTo(address)
                    .applicationProtocol("h3")
                    .defaultStreamReceiveBufferSize(16384L)
                    .connectTimeout(Duration.ofMillis(timeout)).maxIdleTimeout(Duration.ofSeconds(20))
                    .maxOpenPeerInitiatedUnidirectionalStreams(3).maxOpenPeerInitiatedBidirectionalStreams(0)
                    .customTrustManager(TlsTrust.forHost(url.host))
                    .socketFactory { peer ->
                        check(peer == address)
                        DatagramSocket().also { socket ->
                            if ((vpn ?: DnsVpnService.instance)?.protect(socket) == false) { socket.close(); error("DNS socket protection failed") }
                        }
                    }.build()
                var accepted = false
                var timer: ScheduledFuture<*>? = null
                try {
                    synchronized(lifecycle) {
                        if (closed) return@connect null
                        opening = quic
                    }
                    val fresh = Entry(origin, quic, Http3ClientConnectionImpl(quic, false, controls, bodies))
                    timer = deadlines.schedule({ runCatching { quic.close() } }, attempts.remainingMs(8_000), TimeUnit.MILLISECONDS)
                    fresh.http.connect()
                    check(quic.isConnected)
                    synchronized(lifecycle) {
                        if (closed) return@connect null
                        entry = fresh
                        accepted = true
                    }
                    fresh
                } finally {
                    timer?.cancel(false)
                    synchronized(lifecycle) { opening = null }
                    if (!accepted) runCatching { quic.close() }
                }
            }
        } finally { lock.unlock() }
    }

    private fun discard(active: Entry) {
        synchronized(lifecycle) { if (entry === active) entry = null }
        runCatching { active.quic.close() }
    }

    fun query(query: ByteArray, endpoint: String, received: Long = System.nanoTime()): ByteArray? {
        if (closed || query.size !in 12..DnsMessages.MAX_BYTES || !ProfileValidation.isValidPrimary(DnsType.DOH3, endpoint)) return null
        if (singleEndpoint != null && singleEndpoint != endpoint) return null
        val attempts = QuicAttempts(received)
        val acquired = try { slots.tryAcquire(attempts.remainingMs(8_000), TimeUnit.MILLISECONDS) }
            catch (_: InterruptedException) { Thread.currentThread().interrupt(); return null }
        if (!acquired) return null
        var task: Future<HttpResponse<ByteArray>>? = null
        var active: Entry? = null
        try {
            if (closed) return null
            val url = ("https://" + endpoint.substringAfter("://")).toHttpUrl()
            val connection = acquire(url, attempts) ?: return null
            active = connection
            val wire = query.copyOf().also { it[0] = 0; it[1] = 0 }
            val encoded = android.util.Base64.encodeToString(wire, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
            val uri = URI(url.newBuilder().setQueryParameter("dns", encoded).build().toString())
            val remaining = attempts.remainingMs(8_000)
            if (remaining == 0L) return null
            val request = HttpRequest.newBuilder().uri(uri).header("accept", "application/dns-message")
                .timeout(Duration.ofMillis(remaining)).build()
            task = requests.submit<HttpResponse<ByteArray>> { connection.http.send(request, HttpResponse.BodyHandler { BoundedBody() }) }
            val response = task.get(remaining, TimeUnit.MILLISECONDS)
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
            active?.let { if (error is TimeoutException || !it.quic.isConnected || parallelism == 1) discard(it) }
            return null
        } finally { slots.release() }
    }

    override fun close() {
        val connections = synchronized(lifecycle) {
            closed = true
            listOfNotNull(opening, entry?.quic).distinct().also { entry = null }
        }
        connections.forEach { runCatching { it.close() } }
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
