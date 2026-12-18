package app.perfectdnsmanager.data

import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

/** Preserve unsupported personal profiles verbatim across edition/version changes. */
internal object ProfileDocument {
    private val gson = Gson()
    data class Entry(val raw: JsonObject, val profile: DnsProfile?) {
        val hidden: Boolean get() = runCatching { raw.get("isCustom")?.asBoolean == true }.getOrDefault(false) &&
            !ProfileValidation.isUsable(profile)
    }
    data class Document(val entries: List<Entry>, val damaged: Boolean)

    /** Local storage only. Keep complete rows before a truncated tail, never a partial row. */
    fun parse(json: String): Document {
        val entries = mutableListOf<Entry>()
        var damaged = false
        try {
            JsonReader(StringReader(json)).use { reader ->
                reader.strictness = Strictness.STRICT
                reader.beginArray()
                while (reader.hasNext()) {
                    val element = JsonParser.parseReader(reader)
                    if (element.isJsonObject) entries.add(decode(element.asJsonObject))
                    else damaged = true
                }
                reader.endArray()
                if (reader.peek() != JsonToken.END_DOCUMENT) damaged = true
            }
        } catch (_: Exception) {
            damaged = true
        }
        return Document(entries, damaged)
    }

    private fun decode(raw: JsonObject): Entry {
        val profile = runCatching {
            val p = gson.fromJson(raw, DnsProfile::class.java)
            // Gson can put null into Kotlin non-null fields (unknown enum,
            // old or corrupted input). copy() checks them before validation.
            @Suppress("SENSELESS_COMPARISON")
            if (p == null || p.primary == null || p.type == null || p.name == null || p.providerName == null) p
            else p.copy(primary = ProfileValidation.normalizeEndpoint(p.primary),
                name = ProfileValidation.cleanLabel(p.name), providerName = ProfileValidation.cleanLabel(p.providerName))
        }.getOrNull()
        return Entry(raw, profile)
    }

    fun encode(visible: List<DnsProfile>, hidden: List<JsonObject>): String {
        val array = gson.toJsonTree(visible).asJsonArray
        hidden.forEach { array.add(it.deepCopy()) }
        return gson.toJson(array)
    }
    fun id(raw: JsonObject): Long? = runCatching { raw.get("id")?.asLong }.getOrNull()
}
