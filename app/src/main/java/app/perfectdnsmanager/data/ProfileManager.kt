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
        val hidden: List<JsonObject>,
        val damaged: Boolean = false
    ) {
        val visible = DnsProfile.getDefaultPresets() + personal
        var variants: Variants? = null
    }

    // One lock for every instance, including imports and edits from separate activities.
    private fun snapshot(): Snapshot = synchronized(storeLock) {
        val json = prefs.getString("profiles", null)
        cache?.takeIf { it.json == json }?.let { return it }
        val document = json?.let(ProfileDocument::parse)
        val entries = document?.entries.orEmpty()
        val hidden = entries.filter { it.hidden }.map { it.raw }
        val original = entries.mapNotNull { it.profile }.filter {
            it.isCustom && app.perfectdnsmanager.util.ProfileValidation.isUsable(it)
        }
        val personal = original.repairProfileIds(reservedIds(hidden))
        val current = Snapshot(json, personal, hidden, document?.damaged == true)
        // Legacy releases stored the full catalogue. Never migrate a damaged file on read.
        val idsRepaired = original != personal
        val result = if (!current.damaged && (entries.size != personal.size + hidden.size || idsRepaired)) {
            current.write(personal)
        } else current.also { cache = it }
        if (idsRepaired) {
            selection()?.takeIf { it.isCustom && app.perfectdnsmanager.util.ProfileValidation.isUsable(it) }
                ?.savedCopyIn(personal)?.let { replaceSelection(it) }
        }
        result
    }

    private fun reservedIds(hidden: List<JsonObject>): Set<Long> =
        if (hidden.isEmpty()) presetIds else presetIds + hidden.mapNotNull(ProfileDocument::id)

    private fun Snapshot.write(personal: List<DnsProfile>): Snapshot {
        val encoded = if (hidden.isEmpty()) GSON.toJson(personal) else ProfileDocument.encode(personal, hidden)
        prefs.edit {
            // One private, non-exported copy. Keep the original in the same transaction
            // as the first intentional edit, even if it is a replacement import.
            if (damaged) putString(RECOVERY, json)
            putString("profiles", encoded)
        }
        return Snapshot(encoded, personal, hidden).also { cache = it }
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

    internal fun importProfiles(profiles: List<DnsProfile>): Int = synchronized(storeLock) {
        // An import replaces editable profiles only. Archived rows stay local until resetAll.
        val current = snapshot()
        val personal = profiles.filter { it.isCustom }.repairProfileIds(reservedIds(current.hidden))
        current.write(personal).personal.size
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
        val changed = new == null || previous == null || !previous.hasSameEndpoint(new)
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
        // An import may renumber rows. Match the entire endpoint or clear an ambiguous choice.
        replaceSelection(selected.savedCopyIn(loadProfiles()))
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
        old.write(old.personal + stored)
        stored
    }

    // Selection-only imports can share a local ID without referring to that row.
    private fun isSelected(original: DnsProfile): Boolean = selection()?.let {
        it.isCustom && it.id == original.id && it.hasSameEndpoint(original)
    } == true

    fun deleteProfile(profileId: Long): Unit = synchronized(storeLock) {
        val old = snapshot()
        val item = old.personal.singleOrNull { it.id == profileId } ?: return
        val wasSelected = isSelected(item)
        old.write(old.personal - item)
        if (wasSelected) {
            val fallback = if (item.providerName == "NextDNS") loadProfiles().firstOrNull {
                it.id < 0 && it.hasSameEndpoint(item)
            } else null
            replaceSelection(fallback)
        }
    }

    fun updateProfile(updated: DnsProfile): Unit = synchronized(storeLock) {
        val old = snapshot()
        val index = old.personal.indexOfFirst { it.id == updated.id }
        if (index < 0 || !updated.isCustom || !app.perfectdnsmanager.util.ProfileValidation.isUsable(updated)) return
        if (isSelected(old.personal[index])) replaceSelection(updated)
        old.write(old.personal.toMutableList().apply { set(index, updated) })
    }

    fun restoreDefaults(): Unit = synchronized(storeLock) {
        // Presets are always taken from the installed build, never from preferences.
        snapshot()
        Unit
    }

    fun resetAll(): Unit = synchronized(storeLock) {
        accounts.edit { clear() }
        replaceSelection(null)
        prefs.edit { remove("profiles"); remove(RECOVERY) }
        cache = null
    }

    companion object {
        private const val RECOVERY = "profiles_recovery"
        private val GSON = Gson()
        private val storeLock = Any()
        private val presetIds by lazy { DnsProfile.getDefaultPresets().mapTo(mutableSetOf()) { it.id } }
        private var cache: Snapshot? = null
    }
}
