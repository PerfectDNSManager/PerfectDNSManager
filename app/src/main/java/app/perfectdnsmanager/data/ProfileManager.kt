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

    private data class Snapshot(
        val json: String?,
        val personal: List<DnsProfile>,
        val hidden: List<JsonObject>
    ) {
        val visible = DnsProfile.getDefaultPresets() + personal
        var variants: Variants? = null
    }

    // One lock for every instance, including imports and edits from separate activities.
    private fun snapshot(): Snapshot = synchronized(storeLock) {
        val json = prefs.getString("profiles", null)
        cache?.takeIf { it.json == json }?.let { return it }
        val entries = json?.let(ProfileDocument::parse).orEmpty()
        val hidden = entries.filter { it.hidden }.map { it.raw }
        val original = entries.mapNotNull { it.profile }.filter {
            it.isCustom && app.perfectdnsmanager.util.ProfileValidation.isUsable(it)
        }
        val personal = original.repairProfileIds(reservedIds(hidden))
        // Legacy releases stored the full catalogue. Do not rewrite an unreadable document.
        if (entries.size != personal.size + hidden.size || original != personal) {
            val migrated = write(personal, hidden)
            if (original != personal) {
                selection()?.takeIf { it.isCustom && app.perfectdnsmanager.util.ProfileValidation.isUsable(it) }
                    ?.savedCopyIn(personal)?.let { replaceSelection(it) }
            }
            migrated
        } else Snapshot(json, personal, hidden).also { cache = it }
    }

    private fun reservedIds(hidden: List<JsonObject>): Set<Long> =
        if (hidden.isEmpty()) presetIds else presetIds + hidden.mapNotNull(ProfileDocument::id)

    private fun write(personal: List<DnsProfile>, hidden: List<JsonObject>): Snapshot {
        val json = if (hidden.isEmpty()) GSON.toJson(personal) else ProfileDocument.encode(personal, hidden)
        prefs.edit { putString("profiles", json) }
        return Snapshot(json, personal, hidden).also { cache = it }
    }

    fun saveProfiles(profiles: List<DnsProfile>) = synchronized(storeLock) {
        val (valid, invalid) = profiles.filter { it.isCustom }
            .partition(app.perfectdnsmanager.util.ProfileValidation::isUsable)
        val hidden = invalid.map { GSON.toJsonTree(it).asJsonObject }
        write(valid.repairProfileIds(reservedIds(hidden)), hidden)
        Unit
    }

    private val accounts = context.getSharedPreferences("nextdns_profiles", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    private fun accountIds() = accounts.getStringSet("profile_ids", emptySet()).orEmpty()

    private data class Variants(val accounts: Set<String>, val format: String, val rows: List<DnsProfile>)

    fun loadProfiles(): List<DnsProfile> = synchronized(storeLock) {
        val snapshot = snapshot()
        val stored = snapshot.visible
        val ids = accountIds()
        if (ids.isEmpty()) return stored
        // Cache at most one localized view of the current immutable profile snapshot.
        val format = context.getString(R.string.nextdns_profile_name_fmt)
        snapshot.variants?.takeIf { it.accounts == ids && it.format == format }?.let { return it.rows }
        val endpoints = stored.filter { it.isCustom }.mapTo(mutableSetOf()) { it.type to it.primary }
        val variants = ids.sorted().filter(NextDnsProfiles::validId).flatMap { id ->
            val name = context.getString(R.string.nextdns_profile_name_fmt, id)
            // Plain DNS has no account identifier and is already listed as a preset.
            DnsType.entries.filter { it != DnsType.DEFAULT }.map { NextDnsProfiles.profile(id, it, name) }
        }
        val rows = stored + variants.filter { endpoints.add(it.type to it.primary) }
        snapshot.variants = Variants(ids.toSet(), format, rows)
        rows
    }

    internal fun storedProfiles(): List<DnsProfile> = snapshot().visible

    internal fun rememberSystemDot(profile: DnsProfile) = synchronized(storeLock) {
        if (snapshot().visible.none { it.type == DnsType.DOT && it.primary.equals(profile.primary, true) }) {
            addProfile(profile)
        }
    }

    internal fun importProfiles(profiles: List<DnsProfile>): Unit = synchronized(storeLock) {
        // An import replaces editable profiles only. Archived rows stay local until resetAll.
        val hidden = snapshot().hidden
        write(profiles.filter { it.isCustom }.repairProfileIds(reservedIds(hidden)), hidden)
        Unit
    }

    fun addAccount(id: String): Boolean = synchronized(storeLock) {
        val current = accountIds()
        if (id in current) return true
        if (!NextDnsProfiles.validId(id) || current.size >= ConfigValidation.MAX_ACCOUNTS) return false
        accounts.edit { putStringSet("profile_ids", current + id) }
        true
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
            else {
                putString("selected_profile_json", GSON.toJson(new))
                if (new.type != DnsType.DOT) putString("last_method", "VPN")
            }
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

    fun accountProvides(profile: DnsProfile): Boolean {
        if (profile.providerName != "NextDNS" || !profile.isCustom || profile.type == DnsType.DEFAULT) return false
        val id = NextDnsProfiles.resolverId(profile.primary) ?: return false
        return id in accountIds() && NextDnsProfiles.profile(id, profile.type, profile.name).primary == profile.primary
    }

    fun generatedCount(profile: DnsProfile): Int {
        val id = NextDnsProfiles.resolverId(profile.primary) ?: return 0
        return loadProfiles().count {
            it.id < 0 && it.providerName == "NextDNS" && it.isCustom && NextDnsProfiles.resolverId(it.primary) == id
        }
    }

    fun deleteGenerated(profile: DnsProfile): Unit = synchronized(storeLock) {
        if (!isGenerated(profile)) return
        val id = NextDnsProfiles.resolverId(profile.primary) ?: return
        accounts.edit { putStringSet("profile_ids", accountIds() - id) }
        reconcileSelection(profilesReplaced = false, accountsReplaced = true)
    }

    /** Returns the actual stored profile, including a repaired ID, or null at the limit. */
    fun addProfile(profile: DnsProfile): DnsProfile? = insert(profile, ConfigValidation.MAX_PERSONAL_PROFILES)

    // The independently selected address occupies its own slot in a full backup.
    internal fun importSelectedAddress(profile: DnsProfile): DnsProfile? =
        insert(profile, ConfigValidation.MAX_PERSONAL_PROFILES * ConfigValidation.RECOVERY_FACTOR)

    private fun insert(profile: DnsProfile, limit: Int): DnsProfile? = synchronized(storeLock) {
        val old = snapshot()
        if (old.personal.size >= limit || !profile.isCustom ||
            !app.perfectdnsmanager.util.ProfileValidation.isUsable(profile)) return null
        val id = LocalIds(emptyList(), reservedIds(old.hidden) + old.personal.map { it.id })
            .claim(profile.id)
        val stored = if (id == profile.id) profile else profile.copy(id = id)
        write(old.personal + stored, old.hidden)
        stored
    }

    fun deleteProfile(profileId: Long): Unit = synchronized(storeLock) {
        val old = snapshot()
        val item = old.personal.singleOrNull { it.id == profileId } ?: return
        val wasSelected = selection()?.let { it.id == profileId && it.isCustom } == true
        write(old.personal - item, old.hidden)
        if (wasSelected) {
            val fallback = if (item.providerName == "NextDNS") loadProfiles().firstOrNull {
                it.id < 0 && it.type == item.type && it.primary == item.primary
            } else null
            replaceSelection(fallback)
        }
    }

    fun updateProfile(updated: DnsProfile): Unit = synchronized(storeLock) {
        val old = snapshot()
        val index = old.personal.indexOfFirst { it.id == updated.id }
        if (index < 0 || !updated.isCustom || !app.perfectdnsmanager.util.ProfileValidation.isUsable(updated)) return
        if (selection()?.let { it.id == updated.id && it.isCustom } == true) replaceSelection(updated)
        write(old.personal.toMutableList().apply { set(index, updated) }, old.hidden)
    }

    fun restoreDefaults(): Unit = synchronized(storeLock) {
        // Presets are always taken from the installed build, never from preferences.
        snapshot()
        Unit
    }

    fun resetAll(): Unit = synchronized(storeLock) {
        accounts.edit { clear() }
        replaceSelection(null)
        write(emptyList(), emptyList())
        Unit
    }

    companion object {
        private val GSON = Gson()
        private val storeLock = Any()
        private val presetIds by lazy { DnsProfile.getDefaultPresets().mapTo(mutableSetOf()) { it.id } }
        private var cache: Snapshot? = null
    }
}
