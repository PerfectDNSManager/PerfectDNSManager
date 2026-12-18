package app.perfectdnsmanager.data

import app.perfectdnsmanager.util.ProfileValidation

object BenchmarkProfiles {
    data class Target(val profile: DnsProfile, val address: String, val label: String, val allowIpv6: Boolean = true)

    /** Measure addresses independently. A fallback must never be scored as IPv6. */
    fun targets(profiles: List<DnsProfile>, allowIpv6: Boolean, routed: (String) -> Boolean): List<Target> =
        profiles.flatMap { profile ->
            if (profile.type != DnsType.DEFAULT) return@flatMap listOf(Target(profile, profile.primary, profile.name, allowIpv6))
            val addresses = listOf(profile.primary, profile.secondary, profile.primaryV6, profile.secondaryV6)
            addresses.mapIndexedNotNull { slot, address ->
                if (address.isNullOrBlank() || (slot >= 2 && !allowIpv6) || !routed(address)) null
                else {
                    val family = if (slot < 2) "IPv4" else "IPv6"
                    Target(profile, address, "${profile.name} · $family #${1 + slot % 2}")
                }
            }.distinctBy { it.address }
        }

    fun select(profiles: List<DnsProfile>, allowAdblock: Boolean, allowOperator: Boolean, allowDot: Boolean): List<DnsProfile> {
        val seenPresets = mutableSetOf<Pair<DnsType, String>>()
        return profiles.filter {
            ProfileValidation.isUsable(it) &&
            it.type != DnsType.UNBOUND &&
            // Manually saved endpoints are an explicit user choice. Testing DoT
            // opens a TLS connection; it does not change Android Private DNS.
            (it.isCustom || ((allowAdblock || !it.isAdblock) && (allowOperator || !it.isOperatorDns) &&
                (allowDot || it.type != DnsType.DOT)))
        }.filter {
            // Preserve each personal profile's label, including aliases of presets.
            it.isCustom || seenPresets.add(it.type to ProfileValidation.normalizeEndpoint(it.primary))
        }
    }
}
