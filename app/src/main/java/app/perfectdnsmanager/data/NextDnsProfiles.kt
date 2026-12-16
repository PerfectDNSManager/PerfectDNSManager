package app.perfectdnsmanager.data

import java.net.URI

/** Recover the saved account/device identifier when deleting a generated personal profile. */
internal object NextDnsProfiles {
    private val label = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    fun validId(id: String) = label.matches(id)

    // Generated variants live in the account store, never in the exported profile list.
    fun profile(id: String, type: DnsType, name: String): DnsProfile {
        require(validId(id))
        val primary = when (type) {
            DnsType.DOH -> "https://dns.nextdns.io/$id"
            DnsType.DOH3 -> "h3://dns.nextdns.io/$id"
            DnsType.DOQ -> "quic://$id.dns.nextdns.io"
            DnsType.DOT -> "$id.dns.nextdns.io"
            DnsType.UNBOUND -> "unbound://$id.dns.nextdns.io"
            DnsType.DEFAULT -> return DnsProfile.getDefaultPresets().single {
                it.type == DnsType.DEFAULT && it.providerName == "NextDNS"
            }
        }
        // Stable across restarts, independent of language and account ordering.
        val key = java.util.UUID.nameUUIDFromBytes("NextDNS/$id/$type".toByteArray()).mostSignificantBits or Long.MIN_VALUE
        return DnsProfile(id = key, providerName = "NextDNS", name = name, type = type,
            primary = primary,
            descResId = app.perfectdnsmanager.R.string.dns_desc_nextdns_custom,
            isCustom = true, testUrl = "https://test.nextdns.io/")
    }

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
