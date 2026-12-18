package app.perfectdnsmanager.service

import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** A packet's deadline includes queueing and waiting for another caller's handshake. */
internal class QuicAttempts(received: Long, private val clock: () -> Long = System::nanoTime) {
    private val deadline = received + TimeUnit.SECONDS.toNanos(16)
    private var handshakes = 0

    fun remainingMs(limit: Long): Long =
        TimeUnit.NANOSECONDS.toMillis(deadline - clock()).coerceIn(0, limit)

    fun <T> connect(addresses: List<InetAddress>, connect: (InetAddress, Long) -> T): T? {
        for (ip in addresses) {
            // At most two handshakes in total, including a retry after stream closure.
            val timeout = remainingMs(5_000)
            if (timeout == 0L || handshakes >= 2 || Thread.currentThread().isInterrupted) return null
            handshakes++
            try {
                return connect(ip, timeout)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw e
            } catch (e: Exception) {
                if (isCertificateFailure(e) || handshakes >= 2 || ip == addresses.last()) throw e
            }
        }
        return null
    }

    private fun isCertificateFailure(error: Throwable): Boolean {
        var t: Throwable? = error
        repeat(8) {
            val cause = t ?: return false
            if (cause is java.security.cert.CertificateException ||
                cause is javax.net.ssl.SSLPeerUnverifiedException ||
                cause.javaClass.name.contains("certificate", true) ||
                cause.message.orEmpty().let {
                    it.contains("certificate", true) || it.contains("hostname mismatch", true) ||
                        it.contains("bad_certificate", true)
                }) return true
            t = cause.cause
        }
        return false
    }
}

// Kwik calls the address override "proxy". It sends directly to this numeric
// address and keeps URI.host for SNI and certificate verification.
internal fun tech.kwik.core.QuicClientConnection.Builder.routeTo(
    address: InetAddress
): tech.kwik.core.QuicClientConnection.Builder = apply {
    proxy(requireNotNull(address.hostAddress))
    if (address is java.net.Inet6Address) preferIPv6() else preferIPv4()
}
