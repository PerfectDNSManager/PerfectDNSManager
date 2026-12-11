package app.perfectdnsmanager.data

import java.net.URI

/** Recover the saved account/device identifier when deleting a generated personal profile. */
internal object NextDnsProfiles {
    private val label = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    fun resolverId(primary: String): String? = try {
        val value = primary.trim()
        val uri = URI(if (value.contains("://")) value else "tls://$value")
        val host = uri.host?.lowercase()
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) null
        else if (uri.scheme in listOf("https", "h3", "quic") && host == "dns.nextdns.io") {
            uri.rawPath.removePrefix("/").substringBefore('/').takeIf(label::matches)
        } else if (uri.scheme in listOf("tls", "quic", "unbound") && host?.endsWith(".dns.nextdns.io") == true) {
            uri.host.dropLast(".dns.nextdns.io".length).takeIf(label::matches)
        } else null
    } catch (_: Exception) { null }
}
