package app.perfectdnsmanager.data

import androidx.core.content.edit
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
        val selectionRejected: Boolean,
        val rulesPaused: Boolean,
        val prefilterPaused: Boolean,
        val antiDpiPaused: Boolean,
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

        root.addProperty("backupFormat", 2)
        root.addProperty("version", getAppVersion())
        root.addProperty("exportDate", iso8601Now())

        if (includeProfiles) {
            root.add("profiles", gson.toJsonTree(ProfileManager(context).storedProfiles().filter { it.isCustom }))
        }

        val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

        if (includeSelectedProfile) {
            val selectedProfileJson = prefs.getString("selected_profile_json", null)
            if (selectedProfileJson == null) {
                root.add("selectedProfile", com.google.gson.JsonNull.INSTANCE)
            } else {
                val selected = JsonParser.parseString(selectedProfileJson).asJsonObject
                for (key in listOf("name", "providerName")) {
                    selected[key]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.let {
                        selected.addProperty(key, ProfileValidation.cleanLabel(it.asString))
                    }
                }
                root.add("selectedProfile", selected)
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
            root.add("nextDnsProfiles", gson.toJsonTree(nextDnsIds.filter(NextDnsProfiles::validId).sorted()))
        }

        if (includeSettings) {
            val settings = JsonObject()
            for (key in ConfigValidation.settingsKeys) {
                settings.addProperty(key, prefs.getBoolean(key, key == "auto_reconnect_dns"))
            }
            root.add("settings", settings)
            root.add("dnsPrefilter", DnsPrefilterRepository(context).export())
        }

        // A missing section in an old or partial backup means "leave unchanged".
        if (includeSettings) {
            root.add("testDomains", JsonParser.parseString(TestDomains.encode(TestDomains.read(prefs))))
            root.add("excludedApps", JsonParser.parseString(prefs.getString("excluded_apps_json", "[]") ?: "[]"))
        }

        // Avoid producing a backup that the same build cannot read.
        val encoded = root.toString() // Preserve an explicit JSON null, even with Gson defaults.
        val checked = ConfigValidation.parse(encoded)
        require((checked[ConfigValidation.REJECTED_PROFILES_KEY]?.asInt ?: 0) == 0) { "Invalid profiles" }
        return encoded
    }

    // ══════════════════════════════════════════════════════════════
    //  Import
    // ══════════════════════════════════════════════════════════════

    fun importConfig(json: String, importSettings: Boolean = true): ImportResult {
        val root = ConfigValidation.parse(json)

        val profileManager = ProfileManager(context)
        // ── Profiles ──
        var profileCount = 0
        var rejectedProfileCount = root[ConfigValidation.REJECTED_PROFILES_KEY]?.asInt ?: 0
        if (root.has("profiles") && !root.get("profiles").isJsonNull) {
            val profileType = object : TypeToken<List<DnsProfile>>() {}.type
            val parsed: List<DnsProfile?> = gson.fromJson(root.get("profiles"), profileType)
            // Une config importée vient de l'extérieur : on lui applique les
            // mêmes règles que la saisie manuelle, et on jette ce qui est
            // incomplet (Gson contourne les constructeurs Kotlin, donc des
            // champs non-nullables peuvent être null ici).
            val profiles = parsed.filter { ProfileValidation.isUsable(it) }.filterNotNull()
            rejectedProfileCount += parsed.size - profiles.size
            profileCount = profileManager.importProfiles(profiles)
        }

        // ── NextDNS profile IDs ──
        var nextDnsProfileCount = 0
        if (root.has("nextDnsProfiles") && !root.get("nextDnsProfiles").isJsonNull) {
            val idsType = object : TypeToken<List<String>>() {}.type
            val ids: List<String> = gson.fromJson(root.get("nextDnsProfiles"), idsType)
            nextDnsProfileCount = ids.size

            val nextDnsPrefs = context.getSharedPreferences("nextdns_profiles", Context.MODE_PRIVATE)
            nextDnsPrefs.edit { putStringSet("profile_ids", ids.toSet()) }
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
            val selected = if (importedSelected.isCustom) {
                val match = importedSelected.savedCopyIn(profileManager.loadProfiles())
                // A selected NextDNS address is portable without restoring the account
                // or generating its other protocols. Keep the one address as a normal row.
                if (match == null && importedSelected.providerName == "NextDNS" &&
                    NextDnsProfiles.resolverId(importedSelected.primary) != null) {
                    val saved = profileManager.importSelectedAddress(importedSelected)
                    if (saved != null) profileCount++ else rejectedProfileCount++
                    saved
                } else match ?: importedSelected
            } else DnsProfile.getDefaultPresets().firstOrNull { it.id == importedSelected.id } ?: importedSelected
            profileManager.replaceSelection(selected)
            hasSelectedProfile = selected != null
        } else {
            if (root.has("selectedProfile")) profileManager.replaceSelection(null)
            hasSelectedProfile = false
        }

        // ── Rewrite rules ──
        val settings = root.getAsJsonObject("settings")
        val advanced = settings?.get(AdvancedSettings.MASTER)?.takeIf { importSettings }?.asBoolean
        val allowAdvanced = advanced ?: AdvancedSettings.enabled(prefs)
        var rulesPaused = false
        var rewriteRuleCount = 0
        if (root.has("rewriteRules") && !root.get("rewriteRules").isJsonNull) {
            val ruleType = object : TypeToken<List<DnsRewriteRule>>() {}.type
            val rules: List<DnsRewriteRule> = gson.fromJson(root.get("rewriteRules"), ruleType)
            rewriteRuleCount = rules.size

            rulesPaused = !allowAdvanced && rules.any { it.isEnabled }
            DnsRewriteRepository(context).replaceRules(if (rulesPaused) rules.map { it.copy(isEnabled = false) } else rules)
        } else if (advanced == false) {
            rulesPaused = DnsRewriteRepository(context).disableAll()
        }

        if (!root.has("selectedProfile") && (root.has("profiles") || root.has("nextDnsProfiles"))) {
            profileManager.reconcileSelection(root.has("profiles"), root.has("nextDnsProfiles"))
        }

        // Only accept portable settings validated by ConfigValidation. Keep channel and permissions local.
        var settingsRestored = false
        var prefilterPaused = false
        var antiDpiPaused = false
        if (importSettings) {
            val filter = root.getAsJsonObject("dnsPrefilter")
            val transport = settings?.get(AdvancedSettings.TRANSPORT)?.asBoolean
            val pause = !allowAdvanced && (advanced == false || filter != null || transport != null)
            if (pause) {
                prefilterPaused = filter?.get("enabled")?.asBoolean ?: prefs.getBoolean(AdvancedSettings.FILTER, false)
                antiDpiPaused = transport ?: prefs.getBoolean(AdvancedSettings.TRANSPORT, false)
            }
            // Publish one coherent preference snapshot to the live VPN. An import
            // without a local filter must retain both of the user's domain lists.
            val changes = prefs.edit().apply {
                root.get("testDomains")?.let { putString("test_domains_json", it.toString()) }
                root.get("excludedApps")?.let { putString("excluded_apps_json", it.toString()) }
                if (settings != null) {
                    for (key in ConfigValidation.settingsKeys) {
                        settings.get(key)?.let { putBoolean(key, it.asBoolean) }
                    }
                }
                if (filter != null) {
                    DnsPrefilterRepository(context).stage(this, DnsPrefilterRepository.Settings(
                        filter.get("enabled").asBoolean, filter.get("builtin").asBoolean,
                        filter.get("blocked").asString, filter.get("allowed").asString), allowAdvanced)
                }
                if (pause) AdvancedSettings.pause(this)
            }
            if (filter != null) check(changes.commit()) { "Could not persist DNS prefilter settings" }
            else changes.apply()
            settingsRestored = filter != null || settings != null || root.has("testDomains") || root.has("excludedApps")
        }
        return ImportResult(
            profileCount = profileCount,
            rejectedProfileCount = rejectedProfileCount,
            rewriteRuleCount = rewriteRuleCount,
            nextDnsProfileCount = nextDnsProfileCount,
            hasSelectedProfile = hasSelectedProfile,
            selectionRejected = root.has(ConfigValidation.SELECTION_REJECTED),
            rulesPaused = rulesPaused,
            prefilterPaused = prefilterPaused,
            antiDpiPaused = antiDpiPaused,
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

            val refused = root[ConfigValidation.REJECTED_PROFILES_KEY]?.asInt ?: 0
            if (refused > 0) sb.appendLine(context.getString(R.string.import_profiles_rejected, refused))
            if (root.has(ConfigValidation.PROFILES_RETAINED) || root.has(ConfigValidation.ACCOUNTS_RETAINED))
                sb.appendLine(context.getString(R.string.import_keep_lists))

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
            } else if (root.has(ConfigValidation.SELECTION_REJECTED)) {
                sb.appendLine(context.getString(R.string.import_selection_rejected))
            } else if (root.has("selectedProfile")) {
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
                if (enabledCount > 0) sb.appendLine(context.getString(R.string.import_rule_notice))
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
                sb.appendLine(context.getString(R.string.label_value_fmt, context.getString(R.string.split_tunnel_title), appsArray.size().toString()))
                if (appsArray.size() > 0) {
                    appsArray.take(32).forEach { sb.appendLine("  · ${it.asString}") }
                }
            }

            root.getAsJsonObject("dnsPrefilter")?.let { filter ->
                fun state(key: String) = context.getString(if (filter[key].asBoolean) R.string.enabled else R.string.disabled)
                fun line(label: Int, value: String) = context.getString(R.string.label_value_fmt, context.getString(label), value)
                sb.appendLine(line(R.string.prefilter_title, state("enabled")))
                sb.appendLine(line(R.string.prefilter_builtin, state("builtin")))
                sb.appendLine(line(R.string.prefilter_blocked, DnsPrefilter.parseDomains(filter["blocked"].asString).size.toString()))
                sb.appendLine(line(R.string.prefilter_allowed, DnsPrefilter.parseDomains(filter["allowed"].asString).size.toString()))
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
