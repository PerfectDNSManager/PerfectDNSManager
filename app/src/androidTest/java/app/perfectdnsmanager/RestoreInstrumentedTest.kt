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
        assertEquals(encoded, repo.settings().allowed)
        assertEquals(encoded, repo.settings().blocked)
        assertFalse(repo.load().blocks(encoded.substringBefore('\n')))
    }

    @Test fun importedDuplicateIdsAndMissingRuleIdsRemainIndependent() {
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
}
