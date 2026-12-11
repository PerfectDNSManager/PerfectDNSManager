package app.perfectdnsmanager.data

import android.content.Context
import app.perfectdnsmanager.R
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import app.perfectdnsmanager.util.ProfileValidation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class ConfigManager(private val context: Context) {

    private val gson = Gson()

    private fun getAppVersion(): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) { "1.0" }
    }

    data class ImportResult(
        val profileCount: Int,
        /** Profils écartés parce qu'invalides ou incomplets (cf. ProfileValidation). */
        val rejectedProfileCount: Int = 0,
        val rewriteRuleCount: Int,
        val nextDnsProfileCount: Int,
        val hasSelectedProfile: Boolean,
        val settingsRestored: Boolean
    )

    // ══════════════════════════════════════════════════════════════
    //  Export
    // ══════════════════════════════════════════════════════════════

    fun exportConfigSelective(
        includeProfiles: Boolean = true,
        includeSelectedProfile: Boolean = true,
        includeNextDnsProfiles: Boolean = true,
        includeRewriteRules: Boolean = true,
        includeSettings: Boolean = true
    ): String {
        val root = JsonObject()

        root.addProperty("version", getAppVersion())
        root.addProperty("exportDate", iso8601Now())

        val profileManager = ProfileManager(context)
        val profiles = profileManager.loadProfiles()

        if (includeProfiles) {
            root.add("profiles", gson.toJsonTree(profiles))
        }

        val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

        if (includeSelectedProfile) {
            val selectedProfileJson = prefs.getString("selected_profile_json", null)
            if (selectedProfileJson != null) {
                root.add("selectedProfile", JsonParser.parseString(selectedProfileJson))
            }
        }

        if (includeRewriteRules) {
            val rewriteRepo = DnsRewriteRepository(context)
            val rewriteRules = rewriteRepo.getAllRules()
            root.add("rewriteRules", gson.toJsonTree(rewriteRules))
        }

        if (includeNextDnsProfiles) {
            val nextDnsPrefs = context.getSharedPreferences("nextdns_profiles", Context.MODE_PRIVATE)
            val nextDnsIds = nextDnsPrefs.getStringSet("profile_ids", emptySet()) ?: emptySet()
            root.add("nextDnsProfiles", gson.toJsonTree(nextDnsIds.sorted()))
        }

        if (includeSettings) {
            val settings = JsonObject()
            settings.addProperty("auto_reconnect_dns", prefs.getBoolean("auto_reconnect_dns", false))
            settings.addProperty("disable_ipv6", prefs.getBoolean("disable_ipv6", false))
            settings.addProperty("adb_dot_enabled", prefs.getBoolean("adb_dot_enabled", false))
            settings.addProperty("operator_dns_enabled", prefs.getBoolean("operator_dns_enabled", false))
            settings.addProperty("advanced_features_enabled", prefs.getBoolean("advanced_features_enabled", false))
            settings.addProperty("allow_adblock_profiles", prefs.getBoolean("allow_adblock_profiles", false))
            settings.addProperty("show_doq_dns", prefs.getBoolean("show_doq_dns", false))
            settings.addProperty("show_doh3_dns", prefs.getBoolean("show_doh3_dns", false))
            settings.addProperty("show_profile_variants", prefs.getBoolean("show_profile_variants", false))
            settings.addProperty("show_standard_dns", prefs.getBoolean("show_standard_dns", false))
            if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED) settings.addProperty("antidpi_enabled", prefs.getBoolean("antidpi_enabled", false))
            if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED) settings.addProperty("show_unbound_dns", prefs.getBoolean("show_unbound_dns", false))
            root.add("settings", settings)
            if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED) root.add("dnsPrefilter", DnsPrefilterRepository(context).export())
        }

        // Test domains
        val testDomainsJson = prefs.getString("test_domains_json", null)
        if (includeSettings && testDomainsJson != null) {
            root.add("testDomains", JsonParser.parseString(testDomainsJson))
        }

        // Excluded apps (split tunneling)
        val excludedAppsJson = prefs.getString("excluded_apps_json", null)
        if (includeSettings && excludedAppsJson != null) {
            root.add("excludedApps", JsonParser.parseString(excludedAppsJson))
        }

        return gson.newBuilder().setPrettyPrinting().create().toJson(root)
    }

    // ══════════════════════════════════════════════════════════════
    //  Import
    // ══════════════════════════════════════════════════════════════

    fun importConfig(json: String, importSettings: Boolean = true): ImportResult {
        val root = ConfigValidation.parse(json)

        // ── Profiles ──
        var profileCount = 0
        var rejectedProfileCount = 0
        if (root.has("profiles") && !root.get("profiles").isJsonNull) {
            val profileType = object : TypeToken<List<DnsProfile>>() {}.type
            val parsed: List<DnsProfile?> = gson.fromJson(root.get("profiles"), profileType)
            // Une config importée vient de l'extérieur : on lui applique les
            // mêmes règles que la saisie manuelle, et on jette ce qui est
            // incomplet (Gson contourne les constructeurs Kotlin, donc des
            // champs non-nullables peuvent être null ici).
            val profiles = parsed.filter { ProfileValidation.isUsable(it) }.filterNotNull()
            rejectedProfileCount = parsed.size - profiles.size +
                (root.get(ConfigValidation.REJECTED_PROFILES_KEY)?.asInt ?: 0)
            profileCount = profiles.size

            // Save via ProfileManager (SharedPrefs "dns_profiles_v2", key "profiles")
            val profileManager = ProfileManager(context)
            profileManager.saveProfiles(profiles)
        }

        // ── Selected profile ──
        val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val hasSelectedProfile: Boolean
        val importedSelected = if (root.has("selectedProfile") && !root.get("selectedProfile").isJsonNull) {
            runCatching { gson.fromJson(root.get("selectedProfile"), DnsProfile::class.java) }.getOrNull()
        } else null
        if (importedSelected != null && ProfileValidation.isUsable(importedSelected)) {
            // Ce profil devient le résolveur actif : il doit passer la validation
            // avant d'être écrit, pas après.
            prefs.edit().putString("selected_profile_json", gson.toJson(importedSelected)).apply()
            hasSelectedProfile = true
        } else {
            if (root.has("selectedProfile")) prefs.edit().remove("selected_profile_json").apply()
            hasSelectedProfile = false
        }

        // ── Rewrite rules ──
        var rewriteRuleCount = 0
        if (root.has("rewriteRules") && !root.get("rewriteRules").isJsonNull) {
            val ruleType = object : TypeToken<List<DnsRewriteRule>>() {}.type
            val rules: List<DnsRewriteRule> = gson.fromJson(root.get("rewriteRules"), ruleType)
            rewriteRuleCount = rules.size

            // Save directly to SharedPrefs "dns_rewrite_rules", key "rules"
            val rewritePrefs = context.getSharedPreferences("dns_rewrite_rules", Context.MODE_PRIVATE)
            rewritePrefs.edit().putString("rules", gson.toJson(rules)).apply()
        }

        // ── NextDNS profile IDs ──
        var nextDnsProfileCount = 0
        if (root.has("nextDnsProfiles") && !root.get("nextDnsProfiles").isJsonNull) {
            val idsType = object : TypeToken<List<String>>() {}.type
            val ids: List<String> = gson.fromJson(root.get("nextDnsProfiles"), idsType)
            nextDnsProfileCount = ids.size

            val nextDnsPrefs = context.getSharedPreferences("nextdns_profiles", Context.MODE_PRIVATE)
            nextDnsPrefs.edit().putStringSet("profile_ids", ids.toSet()).apply()
        }

        // ── Test domains ──
        if (importSettings && root.has("testDomains") && !root.get("testDomains").isJsonNull) {
            prefs.edit().putString("test_domains_json", root.get("testDomains").toString()).apply()
        }

        // ── Excluded apps (split tunneling) ──
        if (importSettings && root.has("excludedApps") && !root.get("excludedApps").isJsonNull) {
            prefs.edit().putString("excluded_apps_json", root.get("excludedApps").toString()).apply()
        }

        // ── Settings ──
        var settingsRestored = false
        if (importSettings && root.has("settings") && !root.get("settings").isJsonNull) {
            val settings = root.getAsJsonObject("settings")
            val editor = prefs.edit()

            if (settings.has("auto_reconnect_dns")) {
                editor.putBoolean("auto_reconnect_dns", settings.get("auto_reconnect_dns").asBoolean)
            }
            if (settings.has("disable_ipv6")) {
                editor.putBoolean("disable_ipv6", settings.get("disable_ipv6").asBoolean)
            }
            if (settings.has("adb_dot_enabled")) {
                editor.putBoolean("adb_dot_enabled", settings.get("adb_dot_enabled").asBoolean)
            }
            if (settings.has("operator_dns_enabled")) {
                editor.putBoolean("operator_dns_enabled", settings.get("operator_dns_enabled").asBoolean)
            }
            if (settings.has("advanced_features_enabled")) {
                editor.putBoolean("advanced_features_enabled", settings.get("advanced_features_enabled").asBoolean)
            }
            if (settings.has("allow_adblock_profiles")) {
                editor.putBoolean("allow_adblock_profiles", settings.get("allow_adblock_profiles").asBoolean)
            }
            if (settings.has("show_doq_dns")) {
                editor.putBoolean("show_doq_dns", settings.get("show_doq_dns").asBoolean)
            }

            if (settings.has("show_doh3_dns")) editor.putBoolean("show_doh3_dns", settings.get("show_doh3_dns").asBoolean)
            if (settings.has("show_profile_variants")) editor.putBoolean("show_profile_variants", settings.get("show_profile_variants").asBoolean)
            if (settings.has("show_standard_dns")) editor.putBoolean("show_standard_dns", settings.get("show_standard_dns").asBoolean)
            if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED && settings.has("antidpi_enabled")) editor.putBoolean("antidpi_enabled", settings.get("antidpi_enabled").asBoolean)
            if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED && settings.has("show_unbound_dns")) editor.putBoolean("show_unbound_dns", settings.get("show_unbound_dns").asBoolean)
            editor.apply()
            settingsRestored = true
        }

        if (app.perfectdnsmanager.BuildConfig.PDM_ADVANCED && importSettings && root.has("dnsPrefilter")) {
            val filter = root.getAsJsonObject("dnsPrefilter")
            DnsPrefilterRepository(context).save(DnsPrefilterRepository.Settings(
                filter.get("enabled").asBoolean, filter.get("builtin").asBoolean,
                filter.get("blocked").asString, filter.get("allowed").asString))
            settingsRestored = true
        }
        return ImportResult(
            profileCount = profileCount,
            rejectedProfileCount = rejectedProfileCount,
            rewriteRuleCount = rewriteRuleCount,
            nextDnsProfileCount = nextDnsProfileCount,
            hasSelectedProfile = hasSelectedProfile,
            settingsRestored = settingsRestored
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  Summary (human-readable preview of a config JSON)
    // ══════════════════════════════════════════════════════════════

    fun getConfigSummary(json: String): String {
        return try {
            val root = ConfigValidation.parse(json)
            val sb = StringBuilder()

            // Version
            val version = if (root.has("version")) root.get("version").asString else context.getString(R.string.report_conn_unknown)
            sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.version_label), version))

            // Export date
            if (root.has("exportDate") && !root.get("exportDate").isJsonNull) {
                sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.md_date), root.get("exportDate").asString))
            }

            // Profiles
            if (root.has("profiles") && !root.get("profiles").isJsonNull) {
                val profileArray = root.getAsJsonArray("profiles")
                val total = profileArray.size()
                val customCount = profileArray.count { element ->
                    try {
                        element.asJsonObject.get("isCustom")?.asBoolean == true
                    } catch (_: Exception) {
                        false
                    }
                }
                sb.appendLine(context.getString(R.string.config_profiles_summary, total, customCount))
                // Les endpoints DNS sont le VRAI contenu d'une config partagée :
                // sans eux, l'utilisateur validait un import à l'aveugle.
                val endpoints = profileArray.mapNotNull { element ->
                    try {
                        val o = element.asJsonObject
                        val primary = o.get("primary")?.asString ?: return@mapNotNull null
                        val provider = o.get("providerName")?.asString ?: "?"
                        "  · $provider → $primary"
                    } catch (_: Exception) { null }
                }.distinct()
                endpoints.take(12).forEach { sb.appendLine(it) }
                if (endpoints.size > 12) sb.appendLine("  · … +${endpoints.size - 12}")
            } else {
                sb.appendLine(context.getString(R.string.config_profiles_summary, 0, 0))
            }

            // Selected profile
            if (root.has("selectedProfile") && !root.get("selectedProfile").isJsonNull) {
                try {
                    val sp = root.getAsJsonObject("selectedProfile")
                    val provider = sp.get("providerName")?.asString ?: ""
                    val name = sp.get("name")?.asString ?: ""
                    val primary = sp.get("primary")?.asString ?: "?"
                    sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.export_toggle_selected_dns), "$provider - $name"))
                    sb.appendLine("  → $primary")
                } catch (_: Exception) {
                    sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.export_toggle_selected_dns), context.getString(R.string.enabled)))
                }
            } else {
                sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.export_toggle_selected_dns), context.getString(R.string.report_label_none)))
            }

            // Rewrite rules
            if (root.has("rewriteRules") && !root.get("rewriteRules").isJsonNull) {
                val rulesArray = root.getAsJsonArray("rewriteRules")
                val enabledCount = rulesArray.count { element ->
                    try {
                        element.asJsonObject.get("isEnabled")?.asBoolean == true
                    } catch (_: Exception) {
                        false
                    }
                }
                sb.appendLine(context.getString(R.string.config_rules_summary, rulesArray.size(), enabledCount))
                rulesArray.take(16).forEach { rule ->
                    val o = rule.asJsonObject
                    sb.appendLine("  · ${o.get("fromDomain").asString} → ${o.get("toDomain").asString}")
                }
            } else {
                sb.appendLine(context.getString(R.string.config_rules_summary, 0, 0))
            }

            // NextDNS profiles
            if (root.has("nextDnsProfiles") && !root.get("nextDnsProfiles").isJsonNull) {
                val nextDnsArray = root.getAsJsonArray("nextDnsProfiles")
                if (nextDnsArray.size() > 0) {
                    val ids = nextDnsArray.map { it.asString }
                    sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.export_toggle_nextdns), ids.joinToString(", ")))
                } else {
                    sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.export_toggle_nextdns), context.getString(R.string.report_label_none)))
                }
            }

            // Test domains
            if (root.has("testDomains") && !root.get("testDomains").isJsonNull) {
                val domainsArray = root.getAsJsonArray("testDomains")
                val enabledCount = domainsArray.count { element ->
                    try {
                        element.asJsonObject.get("enabled")?.asBoolean == true
                    } catch (_: Exception) {
                        false
                    }
                }
                sb.appendLine(context.getString(R.string.config_domains_summary, domainsArray.size(), enabledCount))
            }

            // Excluded apps (split tunneling)
            if (root.has("excludedApps") && !root.get("excludedApps").isJsonNull) {
                val appsArray = root.getAsJsonArray("excludedApps")
                if (appsArray.size() > 0) {
                    sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.split_tunnel_title), appsArray.size().toString()))
                    appsArray.take(32).forEach { sb.appendLine("  · ${it.asString}") }
                }
            }

            // Settings
            if (root.has("settings") && !root.get("settings").isJsonNull) {
                val settings = root.getAsJsonObject("settings")
                val enabledSettings = settings.entrySet()
                    .filter { it.value.asBoolean }
                    .map { entry -> settingLabel(entry.key) }
                if (enabledSettings.isNotEmpty()) {
                    sb.appendLine(context.getString(R.string.config_settings_enabled, enabledSettings.joinToString(", ")))
                } else {
                    sb.appendLine(context.getString(R.string.config_settings_disabled))
                }
            }

            sb.toString().trimEnd()
        } catch (e: Exception) {
            context.getString(R.string.config_invalid_fmt, e.message ?: context.getString(R.string.result_error))
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  Helpers
    // ══════════════════════════════════════════════════════════════

    private fun settingLabel(key: String): String {
        val resource = when (key) {
            "antidpi_enabled" -> R.string.antidpi_title
            "show_unbound_dns" -> R.string.unbound_profiles
            "auto_reconnect_dns" -> R.string.auto_reconnect_label
            "disable_ipv6" -> R.string.disable_ipv6_label
            "adb_dot_enabled" -> R.string.dns_dot_adb
            "operator_dns_enabled" -> R.string.show_operator_dns
            "advanced_features_enabled" -> R.string.advanced_features_title
            "allow_adblock_profiles" -> R.string.allow_adblock_profiles
            "show_doq_dns" -> R.string.show_doq_dns
            "show_doh3_dns" -> R.string.show_doh3_dns
            "show_profile_variants" -> R.string.show_profile_variants
            "show_standard_dns" -> R.string.show_standard_dns
            else -> return key
        }
        return context.getString(resource)
    }

    private fun iso8601Now(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }
}
