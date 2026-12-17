package app.perfectdnsmanager.data

import android.content.SharedPreferences
import androidx.core.content.edit
import app.perfectdnsmanager.util.ProfileValidation
import org.json.JSONArray
import org.json.JSONObject

internal data class TestDomainEntry(val domain: String, val enabled: Boolean)

/** An explicitly empty list is different from a first launch or a legacy installation. */
internal object TestDomains {
    private const val KEY = "test_domains_json"

    fun read(prefs: SharedPreferences): MutableList<TestDomainEntry> {
        val json = prefs.getString(KEY, null)
        if (json != null) {
            val array = runCatching { JSONArray(json) }.getOrNull() ?: return mutableListOf()
            return (0 until array.length()).mapNotNullTo(mutableListOf()) { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNullTo null
                val name = item.optString("domain").takeIf(ProfileValidation::isHostname) ?: return@mapNotNullTo null
                TestDomainEntry(name, item.optBoolean("enabled", true))
            }
        }
        val fallback = prefs.getString("test_dns_domain", null)?.takeIf(ProfileValidation::isHostname) ?: "ygg.re"
        return mutableListOf(TestDomainEntry(fallback, true))
    }

    fun encode(entries: List<TestDomainEntry>): String = JSONArray().apply {
        entries.forEach { put(JSONObject().put("domain", it.domain).put("enabled", it.enabled)) }
    }.toString()

    fun save(prefs: SharedPreferences, entries: List<TestDomainEntry>) {
        prefs.edit { putString(KEY, encode(entries)) }
    }
}
