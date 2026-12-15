package app.perfectdnsmanager.data

object ProfileCatalog {
    val providerOrder = listOf("Cloudflare", "ControlD", "dns.sb", "NextDNS", "AdGuard",
        "xdp.es", "DNSForge", "DNS4EU", "Digitale Gesellschaft", "Gcore", "UncensoredDNS", "FDN", "Yandex", "Google")
    private val preferredNames = setOf("unfiltered", "unsecured", "standard", "basic")
    private val retiredPresetIds = setOf(101118L, 1080L, 1084L, 1081L, 1082L, 1083L, 1085L, 1240L, 1101L, 1100L, 1102L, 1210L, 1211L, 1212L, 1060L, 1063L, 1064L, 1062L, 1065L, 1620L, 1621L, 1622L, 1623L, 1624L, 1625L, 1626L,
        1319L, 1320L, 101317L, 101318L) // FDN classic and generated Unbound presets
    fun isRetiredPreset(profile: DnsProfile): Boolean = !profile.isCustom && profile.id in retiredPresetIds

    fun groupByProvider(profiles: List<DnsProfile>): LinkedHashMap<String, List<DnsProfile>> {
        val remaining = profiles.groupBy { it.providerName }.toSortedMap()
        val result = linkedMapOf<String, List<DnsProfile>>()
        for (name in providerOrder) remaining.remove(name)?.let { result[name] = it }
        // Keep custom providers alphabetical and operator DNS last.
        val operators = linkedMapOf<String, List<DnsProfile>>()
        for ((name, entries) in remaining) {
            if (entries.any { it.isOperatorDns }) operators[name] = entries else result[name] = entries
        }
        result.putAll(operators)
        return result
    }

    fun visible(profiles: List<DnsProfile>, allowAdblock: Boolean, showVariants: Boolean): List<DnsProfile> {
        val eligible = profiles.filter { !isRetiredPreset(it) && (allowAdblock || it.isCustom || !it.isAdblock) }
        if (showVariants) return eligible
        val seen = mutableSetOf<Pair<String, DnsType>>()
        return eligible.sortedBy {
            if (it.name.lowercase() in preferredNames || it.name.startsWith("ns")) 0 else 1
        }.filter {
            it.isCustom || it.isOperatorDns || it.isAdblock || seen.add(it.providerName to it.type)
        }
    }
}
