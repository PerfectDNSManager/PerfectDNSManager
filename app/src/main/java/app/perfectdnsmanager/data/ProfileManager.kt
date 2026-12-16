package app.perfectdnsmanager.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.edit
import app.perfectdnsmanager.R
import app.perfectdnsmanager.service.DnsVpnService
import com.google.gson.Gson
import com.google.gson.JsonObject

class ProfileManager(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("dns_profiles_v2", Context.MODE_PRIVATE)

    // Cache mémoire de la liste parsée (voir companion `cache`). Process-wide :
    // toutes les instances lisent/écrivent le MÊME fichier prefs, donc une
    // écriture via n'importe quelle instance invalide le cache partagé — sinon
    // une instance long-vécue (ex. DnsSelectionActivity) servirait des profils
    // périmés après une modif faite ailleurs.


    fun saveProfiles(profiles: List<DnsProfile>) {
        val json = GSON.toJson(profiles)
        prefs.edit { putString("profiles", json) }
        // Keep invalid personal profiles on disk for recovery, never in the
        // selectable cache. Otherwise a later edit resurrects hidden entries.
        cache = profiles.filter(app.perfectdnsmanager.util.ProfileValidation::isUsable)
    }

    private val accounts = context.getSharedPreferences("nextdns_profiles", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    private fun accountIds() = accounts.getStringSet("profile_ids", emptySet()).orEmpty()

    fun loadProfiles(): List<DnsProfile> {
        val stored = storedProfiles()
        val ids = accountIds()
        if (ids.isEmpty()) return stored
        val endpoints = stored.filter { it.isCustom }.mapTo(mutableSetOf()) { it.type to it.primary }
        val variants = ids.sorted().filter(NextDnsProfiles::validId).flatMap { id ->
            val name = context.getString(R.string.nextdns_profile_name_fmt, id)
            // Plain DNS has no account identifier and is already listed as a preset.
            DnsType.entries.filter { it != DnsType.DEFAULT }.map { NextDnsProfiles.profile(id, it, name) }
        }
        return stored + variants.filter { endpoints.add(it.type to it.primary) }
    }

    internal fun storedProfiles(): List<DnsProfile> {
        cache?.let { return it }
        val merged = computeProfiles()
        cache = merged
        return merged
    }

    private fun computeProfiles(): List<DnsProfile> {
        val json = prefs.getString("profiles", null)
        if (json == null) {
            // Première utilisation : charger les presets
            val defaults = DnsProfile.getDefaultPresets()
            saveProfiles(defaults)
            return defaults
        }
        // Normaliser AVANT de valider : une URL historique (quic://…/p0 en 2.3.2)
        // doit être migrée, pas écartée.
        val entries = ProfileDocument.parse(json)
        val raw = entries.mapNotNull { it.profile }
        val saved = raw.filter(app.perfectdnsmanager.util.ProfileValidation::isUsable)
        val unusable = entries.filter { it.hidden }.map { it.raw }

        val merged = mergeDefaults(saved)
        // Réécrire si la fusion a changé quelque chose, ou si des presets obsolètes
        // ont été écartés (les profils perso masqués sont conservés tels quels).
        if (merged != saved || entries.size - saved.size != unusable.size) {
            saveWithHidden(merged, unusable)
        }
        return merged
    }

    private fun mergeDefaults(saved: List<DnsProfile>): List<DnsProfile> {
        // Auto-sync presets : mettre à jour les existants + injecter les manquants
        val defaults = DnsProfile.getDefaultPresets()
        val defaultsById = defaults.associateBy { it.id }
        val savedIds = saved.filterNot { it.isCustom }.mapTo(mutableSetOf()) { it.id }

        // Mettre à jour les presets non-custom existants avec les valeurs actuelles
        val updated = saved.map { profile ->
            if (!profile.isCustom && profile.id in defaultsById) {
                defaultsById[profile.id]!!
            } else {
                profile
            }
        }
        // Ajouter les presets manquants
        val missing = defaults.filter { it.id !in savedIds }
        return updated + missing
    }

    internal fun importProfiles(profiles: List<DnsProfile>) {
        saveProfiles(mergeDefaults(profiles))
    }

    private fun selection(): DnsProfile? = runCatching {
        GSON.fromJson(settings.getString("selected_profile_json", null), DnsProfile::class.java)
    }.getOrNull()

    // Only the PDM tunnel is ours to stop. Android Private DNS is managed separately.
    internal fun replaceSelection(new: DnsProfile?) {
        val previous = selection()
        val changed = new == null || previous == null ||
            previous.type != new.type || previous.primary != new.primary || previous.secondary != new.secondary ||
            previous.primaryV6 != new.primaryV6 || previous.secondaryV6 != new.secondaryV6
        settings.edit {
            if (new == null) remove("selected_profile_json")
            else putString("selected_profile_json", GSON.toJson(new))
            if (changed) {
                putBoolean("vpn_active", false)
                remove("vpn_label")
            }
        }
        if (changed) {
            val service = Intent(context, DnsVpnService::class.java)
            // Android may still be bound to the VPN. The explicit stop action
            // closes the tunnel before asking the service to stop itself.
            if (DnsVpnService.isVpnRunning) context.startService(service.setAction(DnsVpnService.ACTION_STOP))
            else context.stopService(service)
        }
    }

    internal fun reconcileSelection(profilesReplaced: Boolean, accountsReplaced: Boolean) {
        val selected = selection() ?: return
        if (!selected.isCustom) return
        val account = selected.providerName == "NextDNS" && NextDnsProfiles.resolverId(selected.primary) != null
        if (!profilesReplaced && !(account && accountsReplaced)) return
        val current = loadProfiles().firstOrNull {
            it.isCustom && it.type == selected.type && it.primary == selected.primary &&
                (it.id == selected.id || account)
        }
        replaceSelection(current)
    }

    fun isGenerated(profile: DnsProfile): Boolean =
        profile.isCustom && profile.providerName == "NextDNS" && profile.id < 0 &&
            storedProfiles().none { it.id == profile.id } &&
            NextDnsProfiles.resolverId(profile.primary) in accountIds()

    fun deleteGenerated(profile: DnsProfile) {
        if (!isGenerated(profile)) return
        val id = NextDnsProfiles.resolverId(profile.primary) ?: return
        accounts.edit { putStringSet("profile_ids", accountIds() - id) }
        reconcileSelection(profilesReplaced = false, accountsReplaced = true)
    }

    /** Profils perso présents sur disque mais masqués car non valides (cf. loadProfiles). */
    private fun hiddenCustom(): List<JsonObject> = ProfileDocument.parse(prefs.getString("profiles", "[]") ?: "[]")
        .filter { it.hidden }.map { it.raw }

    private fun saveWithHidden(profiles: List<DnsProfile>, hidden: List<JsonObject>) {
        prefs.edit { putString("profiles", ProfileDocument.encode(profiles, hidden)) }
        cache = profiles.filter(app.perfectdnsmanager.util.ProfileValidation::isUsable)
    }

    fun addProfile(profile: DnsProfile) {
        val hidden = hiddenCustom()
        val all = storedProfiles().toMutableList()
        all.add(profile)
        saveWithHidden(all, hidden)
    }

    fun deleteProfile(profileId: Long) {
        val hidden = hiddenCustom().filter { ProfileDocument.id(it) != profileId }
        val all = storedProfiles().toMutableList()
        if (!all.removeAll { it.id == profileId && it.isCustom } && all.any { it.id == profileId }) return
        if (selection()?.let { it.id == profileId && it.isCustom } == true) replaceSelection(null)
        saveWithHidden(all, hidden)
    }

    fun updateProfile(updated: DnsProfile) {
        val hidden = hiddenCustom()
        val all = storedProfiles().toMutableList()
        val index = all.indexOfFirst { it.id == updated.id && it.isCustom }
        if (index >= 0) {
            if (selection()?.let { it.id == updated.id && it.isCustom } == true) replaceSelection(updated)
            all[index] = updated
            saveWithHidden(all, hidden)
        }
    }

    fun restoreDefaults() {
        val hidden = hiddenCustom()
        val currentCustom = storedProfiles().filter { it.isCustom }
        val defaults = DnsProfile.getDefaultPresets()
        saveWithHidden(defaults + currentCustom, hidden)
    }

    fun resetAll() {
        accounts.edit { clear() }
        replaceSelection(null)
        val defaults = DnsProfile.getDefaultPresets()
        saveProfiles(defaults)
    }

    companion object {
        // Instance Gson partagée : évite d'en allouer une par ProfileManager.
        private val GSON = Gson()
        // Cache partagé process-wide, invalidé à chaque écriture (saveProfiles).
        @Volatile private var cache: List<DnsProfile>? = null
    }
}
