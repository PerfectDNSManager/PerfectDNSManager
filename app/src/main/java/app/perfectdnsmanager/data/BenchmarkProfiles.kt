package app.perfectdnsmanager.data

import app.perfectdnsmanager.util.ProfileValidation

object BenchmarkProfiles {
    fun select(profiles: List<DnsProfile>, allowAdblock: Boolean, allowOperator: Boolean, allowDot: Boolean): List<DnsProfile> {
        val seenPresets = mutableSetOf<Pair<DnsType, String>>()
        return profiles.filter {
            ProfileValidation.isUsable(it) && !ProfileCatalog.isRetiredPreset(it) &&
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
