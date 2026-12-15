package app.perfectdnsmanager.util

import java.net.InetAddress

/** A single DNS slot. Never change profiles or retry a valid negative answer. */
internal class ClassicDns(ipv4: String, ipv6: String?) {
    private val v4 = InetAddress.getByName(ipv4)
    private val v6 = ipv6?.let { InetAddress.getByName(it) }
    @Volatile private var lastFailure: Long? = null

    fun exchange(send: (InetAddress, Int) -> ByteArray?): ByteArray? {
        val failedAt = lastFailure
        if (v6 == null) return send(v4, 5000)
        if (failedAt != null && System.nanoTime() - failedAt < 30_000_000_000L) {
            // A network change can make IPv4 unavailable during the cooldown.
            return send(v4, 3500) ?: send(v6, 1500)?.also { lastFailure = null }
        }
        val response = send(v6, 1500)
        if (response != null) {
            lastFailure = null
            return response
        }
        lastFailure = System.nanoTime()
        return send(v4, 3500)
    }
}
