package app.perfectdnsmanager

import android.content.SharedPreferences
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType

internal object DnsProtocolVisibility {
    fun allowedTypes(prefs: SharedPreferences): Set<DnsType> = buildSet {
        add(DnsType.DOH)
        if (prefs.getBoolean("show_doh3_dns", false)) add(DnsType.DOH3)
        if (prefs.getBoolean("show_unbound_dns", false)) add(DnsType.UNBOUND)
        if (prefs.getBoolean("adb_dot_enabled", false)) add(DnsType.DOT)
        if (prefs.getBoolean("show_doq_dns", false)) add(DnsType.DOQ)
        if (prefs.getBoolean("show_standard_dns", false) || prefs.getBoolean("operator_dns_enabled", false)) add(DnsType.DEFAULT)
    }

    fun filter(profiles: List<DnsProfile>, prefs: SharedPreferences): List<DnsProfile> {
        val allowed = allowedTypes(prefs)
        val showOperators = prefs.getBoolean("operator_dns_enabled", false)
        val showStandard = prefs.getBoolean("show_standard_dns", false)
        return profiles.filter { profile ->
            profile.type in allowed && when {
                profile.isOperatorDns -> showOperators
                profile.type == DnsType.DEFAULT -> showStandard
                else -> true
            }
        }
    }
}
