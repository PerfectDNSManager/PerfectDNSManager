package app.perfectdnsmanager.data

import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Validate the entire external document before any preference is changed. */
object ConfigValidation {
    private const val LEGACY_BYTES = 1024 * 1024
    private const val MAX_BYTES = 4 * LEGACY_BYTES
    internal const val RECOVERY_FACTOR = 2
    /** Clé interne ajoutée au document validé : nombre de profils écartés. */
    const val REJECTED_PROFILES_KEY = "__rejectedProfiles"
    internal const val SELECTION_REJECTED = "__selectionRejected"
    internal const val PROFILES_RETAINED = "__profilesRetained"
    internal const val ACCOUNTS_RETAINED = "__accountsRetained"
    private val gson = Gson()
    const val MAX_PERSONAL_PROFILES = 512
    const val MAX_ACCOUNTS = 128
    const val MAX_RULES = 256
    const val MAX_DOMAINS = 128
    const val MAX_EXCLUSIONS = 512
    private val appId = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    internal val settingsKeys = setOf("auto_reconnect_dns", "disable_ipv6", "adb_dot_enabled",
        "operator_dns_enabled", "advanced_features_enabled", "show_doq_dns", "show_doh3_dns", "allow_adblock_profiles", "show_profile_variants", "show_standard_dns", "show_unbound_dns", "antidpi_enabled")

    fun parse(json: String): JsonObject {
        require(json.length <= MAX_BYTES) { "Configuration too large" }
        val bytes = json.toByteArray(Charsets.UTF_8).size
        require(bytes <= MAX_BYTES) { "Configuration too large" }
        // Bound nesting before Gson parsing to avoid a deeply nested hostile document.
        var depth = 0; var quoted = false; var escaped = false
        for (c in json) {
            if (quoted) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 16) { "Configuration too deeply nested" } }
                '}', ']' -> depth--
            }
        }
        val document = JsonParser.parseString(json)
        require(document.isJsonObject) { "Expected a configuration object" }
        val root = document.asJsonObject
        listOf(REJECTED_PROFILES_KEY, SELECTION_REJECTED, PROFILES_RETAINED, ACCOUNTS_RETAINED)
            .forEach { root.remove(it) }
        fun rejected(count: Int = 1) {
            root.addProperty(REJECTED_PROFILES_KEY, (root[REJECTED_PROFILES_KEY]?.asInt ?: 0) + count)
        }
        // V2 can recover lists already larger than the editor limits in earlier builds.
        // Keep legacy limits and allow bounded headroom for migration in format 2.
        val recovery = if (root["backupFormat"]?.toString() == "2") RECOVERY_FACTOR else 1
        require(bytes <= LEGACY_BYTES || recovery > 1) { "Configuration too large" }
        fun array(key: String, max: Int, validate: (JsonElement) -> Unit) {
            val value = root.get(key) ?: return
            require(value.isJsonArray && value.asJsonArray.size() <= max) { "Invalid $key" }
            value.asJsonArray.forEach(validate)
        }
        fun text(e: JsonElement?, max: Int = 253): String {
            require(e != null && e.isJsonPrimitive && e.asJsonPrimitive.isString) { "Expected text" }
            return e.asString.also { require(it.isNotBlank() && it.length <= max && it.none { c -> c.isISOControl() }) { "Invalid text" } }
        }
        fun bool(e: JsonElement?) {
            require(e != null && e.isJsonPrimitive && e.asJsonPrimitive.isBoolean) { "Expected boolean" }
        }
        val presetsById by lazy { DnsProfile.getDefaultPresets().associateBy { it.id } }
        fun profile(e: JsonElement) {
            require(e.isJsonObject) { "Invalid profile" }
            val o = e.asJsonObject
            text(o.get("providerName"), 128); text(o.get("name"), 128)
            val p = gson.fromJson(o, DnsProfile::class.java)
            require(ProfileValidation.isUsable(p)) { "Invalid DNS endpoint" }
            p.description?.let { require(it.length <= 4096) }
            p.testUrl?.let { require(ProfileValidation.isHttpsUrl(it)) { "Invalid test URL" } }
            // Resource IDs are local implementation details, never part of trusted input.
            o.addProperty("descResId", 0); o.remove("descResIdArg")
            o.addProperty("primary", ProfileValidation.normalizeEndpoint(p.primary))
            p.secondary?.let { o.addProperty("secondary", ProfileValidation.normalizeEndpoint(it)) }
            val preset = presetsById[p.id]
            o.addProperty("isCustom", p.isCustom || preset == null || preset.primary != p.primary ||
                preset.type != p.type || preset.secondary != p.secondary ||
                preset.primaryV6 != p.primaryV6 || preset.secondaryV6 != p.secondaryV6 ||
                preset.providerName != p.providerName || preset.name != p.name)
        }
        // Un profil invalide n'invalide plus toute la sauvegarde : il est écarté
        // et compté par ConfigManager. Avant, le premier profil refusé faisait
        // rejeter le document entier — y compris tout export fait par la 2.3.2.
        root.get("profiles")?.let { value ->
            // Older exports included the whole catalogue. Give each known preset
            // one free slot, without allowing additional personal profiles.
            require(value.isJsonArray && value.asJsonArray.size() <= MAX_PERSONAL_PROFILES * recovery + presetsById.size) { "Invalid profiles" }
            val kept = com.google.gson.JsonArray()
            value.asJsonArray.forEach { e -> if (runCatching { profile(e) }.isSuccess) kept.add(e) }
            val builtinIds = kept.mapNotNull { item ->
                item.asJsonObject.takeUnless { it["isCustom"].asBoolean }?.get("id")?.asLong
            }.toSet()
            require(kept.size() - builtinIds.size <= MAX_PERSONAL_PROFILES * recovery) { "Invalid profiles" }
            val refused = value.asJsonArray.size() - kept.size()
            rejected(refused)
            // Empty by choice clears the list. An incompatible list must not clear it.
            // Duplicate presets consume quota, but never replace a personal profile.
            if (refused > 0 && kept.none { it.asJsonObject["isCustom"].asBoolean }) {
                root.remove("profiles")
                root.addProperty(PROFILES_RETAINED, true)
            } else root.add("profiles", kept)
        }
        root.get("selectedProfile")?.let {
            if (!it.isJsonNull && runCatching { profile(it) }.isFailure) {
                rejected()
                root.remove("selectedProfile")
                root.addProperty(SELECTION_REJECTED, true)
            }
        }
        array("rewriteRules", MAX_RULES * recovery) { e ->
            require(e.isJsonObject) { "Invalid rewrite rule" }
            val o = e.asJsonObject
            require(ProfileValidation.isHostname(text(o.get("fromDomain"))) &&
                ProfileValidation.isHostname(text(o.get("toDomain")))) { "Invalid rewrite domain" }
            bool(o.get("isEnabled"))
            o.get("id")?.let { require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber && it.toString().toLongOrNull() != null) { "Invalid rule ID" } }
            gson.fromJson(o, DnsRewriteRule::class.java)
        }
        val accounts = linkedSetOf<String>()
        array("nextDnsProfiles", MAX_ACCOUNTS * recovery) { element ->
            val id = element.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            if (id != null && NextDnsProfiles.validId(id)) accounts.add(id) else rejected()
        }
        root.getAsJsonArray("nextDnsProfiles")?.let {
            if (it.size() > 0 && accounts.isEmpty()) {
                root.remove("nextDnsProfiles")
                root.addProperty(ACCOUNTS_RETAINED, true)
            } else root.add("nextDnsProfiles", gson.toJsonTree(accounts))
        }
        array("excludedApps", MAX_EXCLUSIONS * recovery) { require(appId.matches(text(it))) { "Invalid application ID" } }
        array("testDomains", MAX_DOMAINS * recovery) { e ->
            require(e.isJsonObject) { "Invalid test domain" }
            val o = e.asJsonObject
            require(ProfileValidation.isHostname(text(o.get("domain")))) { "Invalid test domain" }
            bool(o.get("enabled"))
        }
        root.get("settings")?.let { value ->
            require(value.isJsonObject) { "Invalid settings" }
            for ((key, v) in value.asJsonObject.entrySet()) {
                require(key in settingsKeys) { "Unknown setting: $key" }; bool(v)
            }
        }
        root.get("dnsPrefilter")?.let { value ->
            require(value.isJsonObject)
            val filter = value.asJsonObject
            require(filter.keySet() == setOf("enabled", "builtin", "blocked", "allowed"))
            bool(filter.get("enabled")); bool(filter.get("builtin"))
            for (key in listOf("blocked", "allowed")) {
                val v = filter.get(key)
                require(v.isJsonPrimitive && v.asJsonPrimitive.isString)
                DnsPrefilter.parseDomains(v.asString)
            }
        }
        root.get("version")?.let { text(it, 64) }
        root.get("exportDate")?.let { text(it, 64) }
        return root
    }
}
