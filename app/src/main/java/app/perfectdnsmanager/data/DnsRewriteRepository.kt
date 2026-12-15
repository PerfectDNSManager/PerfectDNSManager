package app.perfectdnsmanager.data

import androidx.core.content.edit
import android.content.Context
import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class DnsRewriteRepository(context: Context) {
    companion object { const val STORE = "dns_rewrite_rules" }

    private val prefs = context.getSharedPreferences(DnsRewriteRepository.STORE, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<MutableList<DnsRewriteRule>>() {}.type

    fun getAllRules(): MutableList<DnsRewriteRule> {
        val json = prefs.getString("rules", "[]")
        return runCatching {
            val parsed: List<DnsRewriteRule?> = gson.fromJson(json, type) ?: emptyList()
            val valid = mutableListOf<DnsRewriteRule>()
            for (rule in parsed) {
                // Older JSON can contain nulls even for non-null Kotlin properties.
                val from: String? = rule?.fromDomain
                val to: String? = rule?.toDomain
                if (rule != null && from != null && to != null &&
                    ProfileValidation.isHostname(from) && ProfileValidation.isHostname(to)) valid.add(rule)
            }
            valid
        }.getOrDefault(mutableListOf())
    }

    private fun saveRules(rules: List<DnsRewriteRule>) {
        val json = gson.toJson(rules)
        prefs.edit { putString("rules", json) }
    }

    fun disableAll(): Boolean {
        val rules = getAllRules()
        if (rules.none { it.isEnabled }) return false
        rules.forEach { it.isEnabled = false }
        saveRules(rules)
        return true
    }

    fun addRule(rule: DnsRewriteRule) {
        val rules = getAllRules()
        rules.add(0, rule) // Add to the top
        saveRules(rules)
    }

    fun updateRule(rule: DnsRewriteRule) {
        val rules = getAllRules()
        val index = rules.indexOfFirst { it.id == rule.id }
        if (index != -1) {
            rules[index] = rule
            saveRules(rules)
        }
    }

    fun deleteRule(rule: DnsRewriteRule) {
        val rules = getAllRules()
        rules.removeAll { it.id == rule.id }
        saveRules(rules)
    }
}