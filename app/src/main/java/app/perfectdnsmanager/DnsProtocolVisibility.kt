package app.perfectdnsmanager

import android.content.SharedPreferences
import android.os.Build
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType

internal object DnsProtocolVisibility {
    /** Presentation order is also the order of the buttons in the account dialogs. */
    fun personalTypes(prefs: SharedPreferences): List<DnsType> = buildList {
        add(DnsType.DOH)
        if (prefs.getBoolean("show_doh3_dns", false)) add(DnsType.DOH3)
        if (prefs.getBoolean("show_doq_dns", false)) add(DnsType.DOQ)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && prefs.getBoolean("adb_dot_enabled", false)) add(DnsType.DOT)
        if (prefs.getBoolean("show_standard_dns", false)) add(DnsType.DEFAULT)
        if (prefs.getBoolean("show_unbound_dns", false)) add(DnsType.UNBOUND)
    }

    fun allowedTypes(prefs: SharedPreferences): Set<DnsType> = buildSet {
        addAll(personalTypes(prefs))
        if (prefs.getBoolean("operator_dns_enabled", false)) add(DnsType.DEFAULT)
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
