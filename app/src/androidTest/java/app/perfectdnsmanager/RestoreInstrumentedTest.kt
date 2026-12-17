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
}
