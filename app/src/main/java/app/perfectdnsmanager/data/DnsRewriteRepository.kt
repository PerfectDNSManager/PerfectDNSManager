package app.perfectdnsmanager.data

import androidx.core.content.edit
import android.content.Context
import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class DnsRewriteRepository(context: Context) {
    companion object {
        const val STORE = "dns_rewrite_rules"
        private val lock = Any()
    }

    private val prefs = context.getSharedPreferences(DnsRewriteRepository.STORE, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<MutableList<DnsRewriteRule>>() {}.type

    fun getAllRules(): MutableList<DnsRewriteRule> = synchronized(lock) {
        val json = prefs.getString("rules", "[]")
        runCatching {
            val parsed: List<DnsRewriteRule?> = gson.fromJson(json, type) ?: emptyList()
            val valid = mutableListOf<DnsRewriteRule>()
            for (rule in parsed) {
                // Older JSON can contain nulls even for non-null Kotlin properties.
                val from: String? = rule?.fromDomain
                val to: String? = rule?.toDomain
                if (rule != null && from != null && to != null &&
                    ProfileValidation.isHostname(from) && ProfileValidation.isHostname(to)) valid.add(rule)
            }
            val repaired = repair(valid)
            if (repaired != valid) saveRules(repaired)
            repaired
        }.getOrDefault(mutableListOf())
    }

    private fun repair(rules: List<DnsRewriteRule>): MutableList<DnsRewriteRule> {
        val ids = LocalIds(rules.map { it.id })
        return rules.mapTo(mutableListOf()) { it.copy(id = ids.claim(it.id)) }
    }

    internal fun replaceRules(rules: List<DnsRewriteRule>) = synchronized(lock) {
        saveRules(repair(rules))
    }

    private fun saveRules(rules: List<DnsRewriteRule>) {
        val json = gson.toJson(rules)
        prefs.edit { putString("rules", json) }
    }

    fun disableAll(): Boolean = synchronized(lock) {
        val rules = getAllRules()
        if (rules.none { it.isEnabled }) return false
        rules.forEach { it.isEnabled = false }
        saveRules(rules)
        return true
    }

    fun addRule(rule: DnsRewriteRule): Boolean = synchronized(lock) {
        val rules = getAllRules()
        if (rules.size >= ConfigValidation.MAX_RULES) return false
        val id = LocalIds(emptyList(), rules.mapTo(mutableSetOf()) { it.id }).claim(rule.id)
        rules.add(0, rule.copy(id = id))
        saveRules(rules)
        true
    }

    fun updateRule(rule: DnsRewriteRule): Unit = synchronized(lock) {
        val rules = getAllRules()
        val index = rules.indexOfFirst { it.id == rule.id }
        if (index != -1) {
            rules[index] = rule
            saveRules(rules)
        }
    }

    fun deleteRule(rule: DnsRewriteRule): Unit = synchronized(lock) {
        val rules = getAllRules()
        rules.removeAt(rules.indexOfFirst { it.id == rule.id }.takeIf { it >= 0 } ?: return)
        saveRules(rules)
    }
}