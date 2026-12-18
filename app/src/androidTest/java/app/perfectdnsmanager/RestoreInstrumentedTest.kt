package app.perfectdnsmanager

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.CompoundButton
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.*
import org.junit.Assert.*

class RestoreInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val manager = ConfigManager(context)
    private val profiles = ProfileManager(context)
    private val isolated get() = Build.HARDWARE in listOf("ranchu", "goldfish") && context.packageName.endsWith(".design")

    @Before fun init() {
        Assume.assumeTrue(isolated)
        reset()
    }

    @After fun reset() {
        if (isolated) {
            profiles.resetAll()
            prefs.edit().clear().putBoolean("ipv6_blocking_opt_in_v1", true).commit()
        }
    }

    @Test fun switchesFollowImportsWithoutResettingOtherPreferences() {
        prefs.edit().putBoolean("advanced_features_enabled", true).commit()
        ActivityScenario.launch(SettingsActivity::class.java).use { screen ->
            val method = SettingsActivity::class.java.getDeclaredMethod("performImport", String::class.java,
                Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            screen.onActivity {
                method.invoke(it, """{"settings":{"advanced_features_enabled":false,"auto_reconnect_dns":true,"disable_ipv6":true,"show_doq_dns":true}}""", true)
            }
            val deadline = SystemClock.elapsedRealtime() + 15000
            var synced = false
            while (!synced && SystemClock.elapsedRealtime() < deadline) {
                screen.onActivity { view ->
                    fun checked(id: Int) = view.findViewById<CompoundButton>(id).isChecked
                    synced = checked(R.id.switchDisableIpv6) && checked(R.id.switchAutoReconnect) &&
                        !checked(R.id.switchAdvanced) && checked(R.id.switchDoqDns)
                }
                if (!synced) SystemClock.sleep(60)
            }
            assertTrue(synced)
            assertTrue(prefs.getBoolean("show_doq_dns", false))
            assertTrue(prefs.getBoolean("disable_ipv6", false))
        }
    }

    @Test fun defaultNextDnsDialogOffersDohOnly() {
        val intent = Intent(context, DnsProviderDetailActivity::class.java).putExtra("PROVIDER_NAME", "NextDNS")
            .putExtra("IS_NEXTDNS", true)
        ActivityScenario.launch<DnsProviderDetailActivity>(intent).use { screen ->
            screen.onActivity { it.findViewById<android.view.View>(R.id.btnAddProfile).performClick() }
            onView(withText(R.string.dns_type_doh_label)).inRoot(isDialog()).check(matches(isEnabled()))
            for (id in listOf(R.string.dns_type_doq_label, R.string.dns_type_dot_label, R.string.dns_type_standard_label))
                onView(withText(id)).inRoot(isDialog()).check(doesNotExist())
        }
    }

    @Test fun onlyValidDistinctAccountsAreReported() {
        val result = manager.importConfig("""{"nextDnsProfiles":["-demo","demo-","demo","demo"]}""", false)
        assertEquals(1, result.nextDnsProfileCount)
        assertEquals(2, result.rejectedProfileCount)
        assertEquals(1, profiles.loadProfiles().count { it.isCustom && it.type == DnsType.DOH })
    }

    @Test fun mixedLegacyBackupExportsOnlyPersonalProfilesAndCanBeReadAgain() {
        val builtin = DnsProfile.getDefaultPresets()
        val personal = (1..(513 - builtin.size)).map { i ->
            DnsProfile(id = 2000000L + i, providerName = "Demo", name = "Name $i",
                primary = "https://resolver.example/$i", type = DnsType.DOH, isCustom = true)
        }
        manager.importConfig(Gson().toJson(mapOf("profiles" to builtin + personal)), false)
        val backup = manager.exportConfigSelective(true, false, false, false, false)
        assertEquals(personal.size, JsonParser.parseString(backup).asJsonObject["profiles"].asJsonArray.size())
        profiles.resetAll()
        manager.importConfig(backup, false)
        assertEquals(personal.size + builtin.size, profiles.loadProfiles().size)
        assertEquals(personal.map { it.primary }, profiles.loadProfiles().filter { it.isCustom }.map { it.primary })
    }

    @Test fun longStoredListsAreDisplayedAndBackedUpInFull() {
        prefs.edit().putBoolean("advanced_features_enabled", true).commit()
        val names = (0 until 900).joinToString("\n") { "école$it.été.exemple.test" }
        val repo = DnsPrefilterRepository(context)
        repo.save(DnsPrefilterRepository.Settings(true, false, names, names))
        val encoded = repo.settings().blocked
        assertTrue(encoded.length > DnsPrefilter.MAX_TEXT)
        ActivityScenario.launch(DnsPrefilterActivity::class.java).use { screen ->
            screen.onActivity {
                for (id in listOf(R.id.prefilterBlocked, R.id.prefilterAllowed))
                    assertEquals(encoded, it.findViewById<EditText>(id).text.toString())
            }
        }
        val backup = manager.exportConfigSelective(false, false, false, false, true)
        repo.save(DnsPrefilterRepository.Settings(false, false, "", ""))
        manager.importConfig(backup)
        assertTrue(repo.settings().enabled)
        assertEquals(encoded, repo.settings().allowed)
        assertEquals(encoded, repo.settings().blocked)
        assertFalse(repo.load().blocks(encoded.substringBefore('\n')))
    }

    @Test fun importedDuplicateIdsAndMissingRuleIdsRemainIndependent() {
        prefs.edit().putBoolean("advanced_features_enabled", true).commit()
        val first = DnsProfile(400000, "Demo", "one", DnsType.DOH, "https://one.example/q", isCustom = true)
        val second = first.copy(name = "two", primary = "https://two.example/q")
        val rules = listOf("one", "two").map {
            mapOf("fromDomain" to "$it.example.", "toDomain" to "target.example.", "isEnabled" to true)
        }
        manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(first, second),
            "selectedProfile" to second, "rewriteRules" to rules)))
        val rows = profiles.loadProfiles().filter { it.isCustom }
        assertEquals(2, rows.map { it.id }.distinct().size)
        profiles.deleteProfile(rows.first().id)
        assertEquals(rows[1], profiles.loadProfiles().single { it.isCustom })
        assertEquals(rows[1], Gson().fromJson(prefs.getString("selected_profile_json", null), DnsProfile::class.java))
        val repository = DnsRewriteRepository(context)
        try {
            val stored = repository.getAllRules()
            assertEquals(2, stored.map { it.id }.distinct().size)
            assertEquals("target.example", DnsRewriteIndex.from(stored).target("ONE.EXAMPLE"))
            repository.deleteRule(stored.first())
            assertEquals(stored[1], repository.getAllRules().single())
        } finally { repository.replaceRules(emptyList()) }
    }

    @Test fun restoredDohReplacesStaleAdbMethod() {
        prefs.edit().putString("last_method", "ADB").putBoolean("auto_reconnect_dns", true).commit()
        val doh = DnsProfile.getDefaultPresets().first { it.type == DnsType.DOH }
        manager.importConfig(Gson().toJson(mapOf("selectedProfile" to doh)))
        assertEquals("VPN", prefs.getString("last_method", null))
        assertTrue(prefs.getBoolean("auto_reconnect_dns", false))
    }

    @Test fun fullBackupReplacesDefaultsButPartialImportKeepsLists() {
        val full = manager.exportConfigSelective()
        val disabled = listOf(TestDomainEntry("off.example", false))
        TestDomains.save(prefs, disabled)
        prefs.edit().putString("excluded_apps_json", """["org.example"]""").commit()
        manager.importConfig("""{"settings":{"show_standard_dns":true}}""")
        assertTrue(TestDomains.read(prefs).none { it.enabled })
        assertEquals("""["org.example"]""", prefs.getString("excluded_apps_json", ""))
        manager.importConfig(full)
        assertEquals("[]", prefs.getString("excluded_apps_json", ""))
        assertEquals(listOf(TestDomainEntry("ygg.re", true)), TestDomains.read(prefs))
        manager.importConfig("""{"testDomains":[]}""")
        assertTrue(TestDomains.read(prefs).isEmpty())
    }

    @Test fun selectedNextDnsRestoresOneAddressWithoutGeneratingSiblings() {
        profiles.addAccount("demo123")
        val doh = profiles.loadProfiles().single { it.isCustom && it.type == DnsType.DOH }
        profiles.replaceSelection(doh)
        val backup = manager.exportConfigSelective(includeNextDnsProfiles = false)
        profiles.resetAll()
        manager.importConfig(backup)
        val restored = profiles.loadProfiles().single { it.isCustom }
        assertEquals(doh.primary, restored.primary)
        assertFalse(profiles.isGenerated(restored))
        assertEquals(restored, Gson().fromJson(prefs.getString("selected_profile_json", null), DnsProfile::class.java))
    }

    @Test fun oversizedLegacyAccountsAreRecoverableButNewEntriesAreBounded() {
        val old = (0..ConfigValidation.MAX_ACCOUNTS).map { "id$it" }.toSet()
        context.getSharedPreferences("nextdns_profiles", 0).edit().putStringSet("profile_ids", old).commit()
        assertFalse(profiles.addAccount("extra"))
        val backup = manager.exportConfigSelective()
        profiles.resetAll()
        assertEquals(old.size, manager.importConfig(backup).nextDnsProfileCount)
    }

    @Test fun prefilterPreviewReflectsStateAndCounts() {
        fun summary(enabled: Boolean, blocked: String) = manager.getConfigSummary(
            """{"dnsPrefilter":{"builtin":false,"enabled":$enabled,"blocked":"$blocked","allowed":""}}""")
        assertNotEquals(summary(false, ""), summary(true, ""))
        assertNotEquals(summary(true, ""), summary(true, "one.example"))
    }

    @Test fun partialImportPausesLocalFilteringWithoutForgettingLists() {
        val repository = DnsPrefilterRepository(context)
        prefs.edit().putBoolean("advanced_features_enabled", true).putBoolean("antidpi_enabled", true).commit()
        val filter = DnsPrefilterRepository.Settings(true, false, "example.org", "allowed.example.org")
        repository.save(filter)
        val off = """{"settings":{"advanced_features_enabled":false}}"""
        assertFalse(manager.importConfig(off, importSettings = false).prefilterPaused)
        assertTrue(repository.load().blocks("example.org"))
        assertTrue(prefs.getBoolean("antidpi_enabled", false))
        val result = manager.importConfig(off)
        assertTrue(result.prefilterPaused && result.antiDpiPaused)
        assertFalse(prefs.getBoolean("dns_prefilter_enabled", true))
        assertFalse(prefs.getBoolean("antidpi_enabled", true))
        assertEquals(filter.copy(enabled = false), repository.settings())
        manager.importConfig("""{"settings":{"advanced_features_enabled":true}}""")
        assertFalse(repository.load().blocks("example.org"))
    }

    @Test fun hiddenFilterCannotBecomeActiveOnRestoreOrUpgrade() {
        val repository = DnsPrefilterRepository(context)
        val filter = """{"enabled":true,"builtin":false,"blocked":"example.org","allowed":"allowed.example.org"}"""
        val hidden = """{"settings":{"advanced_features_enabled":false,"antidpi_enabled":true},"dnsPrefilter":$filter}"""
        val result = manager.importConfig(hidden)
        assertTrue(result.prefilterPaused && result.antiDpiPaused)
        assertFalse(repository.settings().enabled)
        assertFalse(repository.load().blocks("example.org"))
        assertTrue(manager.importConfig("""{"dnsPrefilter":$filter}""").prefilterPaused)
        prefs.edit().putBoolean("dns_prefilter_enabled", true).putBoolean("antidpi_enabled", true).commit()
        AdvancedSettings.pauseIfHidden(prefs)
        prefs.edit().putBoolean("advanced_features_enabled", true).commit()
        assertFalse(repository.settings().enabled)
        assertFalse(prefs.getBoolean("antidpi_enabled", true))
        assertFalse(manager.importConfig("""{"dnsPrefilter":$filter}""").prefilterPaused)
        assertTrue(repository.load().blocks("example.org"))
        assertFalse(repository.load().blocks("allowed.example.org"))
    }

    private fun personal() = DnsProfile(911100, "Personal", "Home", DnsType.DOH,
        "https://home.example/dns-query", isCustom = true)

    private fun selectedProfile(): DnsProfile? =
        Gson().fromJson(prefs.getString("selected_profile_json", null), DnsProfile::class.java)

    @Test fun equivalentAddressesStaySelectedUntilTheirRowIsRemoved() {
        val classic = personal().copy(type = DnsType.DEFAULT, primary = "1.1.1.1", primaryV6 = "2001:db8::1")
        val dot = personal().copy(type = DnsType.DOT, primary = "DNS.EXAMPLE.ORG")
        for ((original, replacement) in listOf(
            classic to classic.copy(secondary = ""),
            classic to classic.copy(primaryV6 = "2001:db8:0:0:0:0:0:1"),
            dot to dot.copy(primary = "dns.example.org")
        )) {
            val stored = requireNotNull(profiles.addProfile(original))
            profiles.replaceSelection(stored)
            prefs.edit().putBoolean("vpn_active", true).commit()
            manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(replacement))))
            assertEquals(replacement, selectedProfile())
            assertTrue(prefs.getBoolean("vpn_active", false))
            manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(replacement), "selectedProfile" to original)))
            profiles.deleteProfile(replacement.id)
            assertNull(selectedProfile())
            assertFalse(prefs.getBoolean("vpn_active", true))
        }
    }

    @Test fun damagedProfilesRecoverCompleteRowsAndArchiveRawDocumentOnlyOnEdit() {
        val store = context.getSharedPreferences("dns_profiles_v2", 0)
        val local = personal().copy(id = DnsProfile.getDefaultPresets().first().id)
        val broken = """[${Gson().toJson(local)},{"isCustom":true,"type":"FUTURE"},"""
        store.edit().putString("profiles", broken).commit()
        profiles.replaceSelection(local)
        val repaired = profiles.loadProfiles().single { it.isCustom }
        assertNotEquals(local.id, repaired.id)
        assertEquals(repaired, selectedProfile())
        assertEquals(broken, store.getString("profiles", null))
        assertFalse(store.contains("profiles_recovery"))
        assertNotNull(profiles.addProfile(personal().copy(primary = "https://other.example/dns-query")))
        assertEquals(broken, store.getString("profiles_recovery", null))
        assertTrue(profiles.loadProfiles().contains(repaired))
        assertTrue(store.getString("profiles", "")!!.contains("FUTURE"))
        profiles.deleteProfile(repaired.id)
        assertNull(selectedProfile())
        assertEquals(broken, store.getString("profiles_recovery", null))
        assertFalse(manager.exportConfigSelective().contains("FUTURE"))
        profiles.resetAll()
        assertFalse(store.contains("profiles_recovery"))
    }

    @Test fun explicitImportArchivesAnUnreadableLocalDocument() {
        val store = context.getSharedPreferences("dns_profiles_v2", 0)
        store.edit().putString("profiles", "not-json").commit()
        manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(personal()))))
        assertEquals("not-json", store.getString("profiles_recovery", null))
        assertEquals(personal(), profiles.loadProfiles().single { it.isCustom })
    }

    @Test fun duplicatePresetsAndRejectedProfileKeepPersonalList() {
        val local = requireNotNull(profiles.addProfile(personal()))
        profiles.replaceSelection(local)
        val builtin = DnsProfile.getDefaultPresets().first()
        val document = Gson().toJson(mapOf("profiles" to listOf(builtin, builtin, mapOf("type" to "FUTURE"))))
        assertTrue(manager.getConfigSummary(document).contains(context.getString(R.string.import_keep_lists)))
        val result = manager.importConfig(document)
        assertEquals(1, result.rejectedProfileCount)
        assertEquals(0, result.profileCount)
        assertEquals(local, profiles.loadProfiles().single { it.isCustom })
        assertEquals(local, selectedProfile())
        manager.importConfig("""{"profiles":[]}""")
        assertNull(selectedProfile())
        assertFalse(profiles.loadProfiles().any { it.isCustom })
    }

    @Test fun legacyImportCountsOnlyStoredPersonalRows() {
        val builtin = DnsProfile.getDefaultPresets().first()
        fun restore(vararg rows: DnsProfile) =
            manager.importConfig(Gson().toJson(mapOf("profiles" to rows))).profileCount
        assertEquals(0, restore(builtin))
        assertEquals(1, restore(builtin, personal(), builtin))
        assertEquals(personal(), profiles.loadProfiles().single { it.isCustom })
    }

    @Test fun renumberingKeepsTheSameSelectionWithoutStoppingVpn() {
        val local = requireNotNull(profiles.addProfile(personal()))
        profiles.replaceSelection(local)
        prefs.edit().putBoolean("vpn_active", true).commit()
        val replacement = local.copy(id = local.id + 1)
        manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(replacement))), false)
        assertEquals(replacement, selectedProfile())
        assertTrue(prefs.getBoolean("vpn_active", false))
        val edited = replacement.copy(primary = "https://new.example/dns-query")
        profiles.updateProfile(edited)
        assertEquals(edited, selectedProfile())
        assertFalse(prefs.getBoolean("vpn_active", true))
    }

    @Test fun ambiguousRenumberingDoesNotSelectAnArbitraryRow() {
        val row = requireNotNull(profiles.addProfile(personal()))
        profiles.replaceSelection(row)
        manager.importConfig(Gson().toJson(mapOf("profiles" to listOf(
            row.copy(id = row.id + 1), row.copy(id = row.id + 2)))))
        assertNull(selectedProfile())
    }

    @Test fun detachedSelectionSurvivesEditsAndDeletionOfAnotherAddressWithSameId() {
        val row = requireNotNull(profiles.addProfile(personal()))
        val other = row.copy(primary = "https://remote.example/dns-query")
        manager.importConfig(Gson().toJson(mapOf("selectedProfile" to other)), false)
        assertEquals(other, selectedProfile())
        profiles.updateProfile(row.copy(name = "Renamed"))
        assertEquals(other, selectedProfile())
        profiles.deleteProfile(row.id)
        assertEquals(other, selectedProfile())
    }

    @Test fun secondaryAddressIsPartOfProfileIdentity() {
        val row = requireNotNull(profiles.addProfile(personal().copy(type = DnsType.DEFAULT,
            primary = "1.1.1.1", secondary = "1.0.0.1")))
        val other = row.copy(secondary = "8.8.8.8")
        manager.importConfig(Gson().toJson(mapOf("selectedProfile" to other)), false)
        profiles.deleteProfile(row.id)
        assertEquals(other, selectedProfile())
    }

    @Test fun refusedListsAreNotEmptyLists() {
        val local = requireNotNull(profiles.addProfile(personal()))
        assertTrue(profiles.addAccount("demo123"))
        val bad = """{"profiles":[{"type":"FUTURE"}],"nextDnsProfiles":["-bad"]}"""
        val empty = """{"profiles":[],"nextDnsProfiles":[]}"""
        assertNotEquals(manager.getConfigSummary(empty), manager.getConfigSummary(bad))
        assertEquals(2, manager.importConfig(bad).rejectedProfileCount)
        assertTrue(local in profiles.loadProfiles())
        assertEquals(5, profiles.loadProfiles().count(profiles::isGenerated))
        manager.importConfig(empty)
        assertFalse(profiles.loadProfiles().any { it.isCustom })
    }

    @Test fun localArchiveSurvivesFullRestoreUntilReset() {
        val store = context.getSharedPreferences("dns_profiles_v2", 0)
        val raw = """{"isCustom":true,"id":911100,"providerName":"Demo","type":"FUTURE","extra":[1,2]}"""
        store.edit().putString("profiles", "[$raw]").commit()
        val saved = requireNotNull(profiles.addProfile(personal()))
        assertNotEquals(911100L, saved.id)
        val full = manager.exportConfigSelective()
        assertFalse(full.contains("FUTURE"))
        manager.importConfig(full)
        val archived = JsonParser.parseString(store.getString("profiles", null)!!).asJsonArray
        assertTrue(archived.any { it == JsonParser.parseString(raw) })
        assertEquals(saved, profiles.loadProfiles().single { it.isCustom })
        profiles.resetAll()
        assertFalse(store.getString("profiles", "")!!.contains("FUTURE"))
    }

    @Test fun explicitNoSelectionDiffersFromPartialBackup() {
        val full = manager.exportConfigSelective()
        val partial = manager.exportConfigSelective(includeSelectedProfile = false)
        assertTrue(JsonParser.parseString(full).asJsonObject["selectedProfile"].isJsonNull)
        assertFalse(JsonParser.parseString(partial).asJsonObject.has("selectedProfile"))
        profiles.replaceSelection(profiles.loadProfiles().first { it.type == DnsType.DOH })
        manager.importConfig(partial)
        assertTrue(prefs.contains("selected_profile_json"))
        manager.importConfig(full)
        assertFalse(prefs.contains("selected_profile_json"))
    }

    @Test fun rejectedSelectionIsReportedAndDoesNotClearValidChoice() {
        profiles.replaceSelection(profiles.loadProfiles().first { it.type == DnsType.DOH })
        val before = prefs.getString("selected_profile_json", null)
        val raw = """{"selectedProfile":{"type":"FUTURE"}}"""
        assertTrue(manager.getConfigSummary(raw).contains(context.getString(R.string.import_selection_rejected)))
        val result = manager.importConfig(raw)
        assertTrue(result.selectionRejected)
        assertEquals(1, result.rejectedProfileCount)
        assertEquals(before, prefs.getString("selected_profile_json", null))
    }

    @Test fun multilineLabelsDoNotBreakExistingBackups() {
        val old = personal().copy(name = "Home\nOffice")
        assertNull(profiles.addProfile(old))
        context.getSharedPreferences("dns_profiles_v2", 0).edit().putString("profiles", Gson().toJson(listOf(old))).commit()
        prefs.edit().putString("selected_profile_json", Gson().toJson(old)).commit()
        val full = manager.exportConfigSelective()
        assertEquals(0, manager.importConfig(full).rejectedProfileCount)
        val restored = profiles.loadProfiles().single { it.isCustom }
        assertEquals("Home Office", restored.name)
        assertEquals(restored, Gson().fromJson(prefs.getString("selected_profile_json", null), DnsProfile::class.java))
    }

    @Test fun ruleStateFollowsEffectiveAdvancedSetting() {
        val repo = DnsRewriteRepository(context)
        val raw = """{"settings":{"advanced_features_enabled":true},"rewriteRules":[
            {"fromDomain":"a.example","toDomain":"b.example","isEnabled":true}]}"""
        try {
            assertTrue(manager.importConfig(raw, false).rulesPaused)
            assertFalse(repo.getAllRules().single().isEnabled)
            assertFalse(manager.importConfig(raw, true).rulesPaused)
            assertTrue(repo.getAllRules().single().isEnabled)
            manager.importConfig("""{"settings":{"advanced_features_enabled":false}}""")
            assertFalse(repo.getAllRules().single().isEnabled)
        } finally { repo.replaceRules(emptyList()) }
    }

    @Test fun independentAddressAndAccountShareExactlyOneRowPerProtocol() {
        profiles.addAccount("demo123")
        profiles.replaceSelection(profiles.loadProfiles().single { it.isCustom && it.type == DnsType.DOH })
        val single = manager.exportConfigSelective(includeNextDnsProfiles = false)
        profiles.resetAll()
        manager.importConfig(single)
        val address = profiles.loadProfiles().single { it.isCustom }
        profiles.addAccount("demo123")
        val rows = profiles.loadProfiles()
        assertSame(rows, profiles.loadProfiles())
        val generated = rows.first(profiles::isGenerated)
        assertEquals(4, profiles.generatedCount(generated))
        assertTrue(profiles.accountProvides(address))
        profiles.deleteGenerated(generated)
        assertEquals(listOf(address), profiles.loadProfiles().filter { it.isCustom })
        profiles.addAccount("demo123")
        profiles.deleteProfile(address.id)
        val selected = Gson().fromJson(prefs.getString("selected_profile_json", null), DnsProfile::class.java)
        assertTrue(profiles.isGenerated(selected))
        assertEquals(5, profiles.generatedCount(selected))
    }
}
