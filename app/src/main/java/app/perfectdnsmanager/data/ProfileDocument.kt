package app.perfectdnsmanager.data

import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Preserve unsupported personal profiles verbatim across edition/version changes. */
internal object ProfileDocument {
    private val gson = Gson()
    data class Entry(val raw: JsonObject, val profile: DnsProfile?) {
        val hidden: Boolean get() = runCatching { raw.get("isCustom")?.asBoolean == true }.getOrDefault(false) &&
            !ProfileValidation.isUsable(profile)
    }
    fun parse(json: String): List<Entry> = runCatching {
        JsonParser.parseString(json).asJsonArray.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val raw = element.asJsonObject
            val profile = runCatching {
                val p = gson.fromJson(raw, DnsProfile::class.java)
                // Gson can put null into Kotlin non-null fields (unknown enum,
                // old or corrupted input). copy() checks them before validation.
                @Suppress("SENSELESS_COMPARISON")
                if (p == null || p.primary == null || p.type == null || p.name == null || p.providerName == null) p
                else p.copy(primary = ProfileValidation.normalizeEndpoint(p.primary),
                    name = ProfileValidation.cleanLabel(p.name), providerName = ProfileValidation.cleanLabel(p.providerName))
            }.getOrNull()
            Entry(raw, profile)
        }
    }.getOrDefault(emptyList())

    fun encode(visible: List<DnsProfile>, hidden: List<JsonObject>): String {
        val array = gson.toJsonTree(visible).asJsonArray
        hidden.forEach { array.add(it.deepCopy()) }
        return gson.toJson(array)
    }
    fun id(raw: JsonObject): Long? = runCatching { raw.get("id")?.asLong }.getOrNull()
}
