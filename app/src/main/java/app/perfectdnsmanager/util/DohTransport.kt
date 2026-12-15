package app.perfectdnsmanager.util

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Same endpoint, TLS name and wire constraints for the VPN and the benchmark. */
internal object DohTransport {
    /** Map of IP-based DoH endpoints to their correct TLS/SNI hostname */
    private val DOH_SNI_MAP = mapOf(
        "9.9.9.9" to "dns.quad9.net",
        "9.9.9.10" to "dns10.quad9.net",
        "9.9.9.11" to "dns11.quad9.net",
        "9.9.9.12" to "dns12.quad9.net",
        "149.112.112.112" to "dns.quad9.net",
        "149.112.112.9" to "dns.quad9.net",
        "149.112.112.10" to "dns10.quad9.net",
        "149.112.112.11" to "dns11.quad9.net",
        "149.112.112.12" to "dns12.quad9.net",
        "1.1.1.1" to "cloudflare-dns.com",
        "1.0.0.1" to "cloudflare-dns.com",
        "1.1.1.2" to "security.cloudflare-dns.com",
        "1.0.0.2" to "security.cloudflare-dns.com",
        "1.1.1.3" to "family.cloudflare-dns.com",
        "1.0.0.3" to "family.cloudflare-dns.com",
        "8.8.8.8" to "dns.google",
        "8.8.4.4" to "dns.google"
    )

    fun request(url: String, query: ByteArray): Request {
        require(query.size in 12..DnsMessages.MAX_BYTES)
        // For IP-based URLs (e.g. https://9.9.9.9/dns-query), rewrite to hostname for TLS/SNI
        val finalUrl = run {
            val parsed = java.net.URL(url)
            require(parsed.protocol.equals("https", true) && parsed.userInfo == null && parsed.ref == null)
            val host = parsed.host
            val isIpHost = ProfileValidation.isIpv4(host)
            if (isIpHost) {
                val tlsHost = DOH_SNI_MAP[host] ?: host
                val path = if (parsed.path.isNullOrEmpty()) "/dns-query" else parsed.path
                val port = if (parsed.port > 0) ":${parsed.port}" else ""
                "https://$tlsHost$port$path" + (parsed.query?.let { "?$it" } ?: "")
            } else url
        }

        return Request.Builder().url(finalUrl)
            .post(query.toRequestBody("application/dns-message".toMediaType()))
            .header("Accept", "application/dns-message").build()
    }

    fun exchange(client: OkHttpClient, url: String, query: ByteArray): ByteArray? =
        client.newCall(request(url, query)).execute().use { readResponse(it) }

    internal fun readResponse(response: Response): ByteArray? {
        if (!response.isSuccessful || !response.header("Content-Type")?.substringBefore(';')
                ?.trim().equals("application/dns-message", ignoreCase = true)) return null
        val body = response.body
        if (body.contentLength() > DnsMessages.MAX_BYTES) return null
        val source = body.source()
        if (source.request(DnsMessages.MAX_BYTES + 1L)) return null
        return source.readByteArray().takeIf { it.size >= 12 }
    }
}
