package app.perfectdnsmanager

import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.EditText
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ClassicDns
import com.google.gson.Gson
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Destructive cases use only the disposable emulator's debug package. */
@RunWith(AndroidJUnit4::class)
class ProfileConsistencyInstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val manager = ProfileManager(context)
    private val config = ConfigManager(context)
    private val selection = "selected_profile_json"

    @Before fun init() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish") && context.packageName.endsWith(".design"))
        manager.resetAll()
    }

    @After fun cleanup() {
        if (Build.HARDWARE in listOf("ranchu", "goldfish") && context.packageName.endsWith(".design")) manager.resetAll()
    }

    private fun detail(provider: String) = ActivityScenario.launch<DnsProviderDetailActivity>(
        Intent(context, DnsProviderDetailActivity::class.java).putExtra("PROVIDER_NAME", provider)
            .putExtra("IS_NEXTDNS", provider == "NextDNS"))

    private fun openEditor(scenario: ActivityScenario<DnsProviderDetailActivity>, profile: DnsProfile) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        var ready = false
        while (!ready && android.os.SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { ready = it.hasWindowFocus() }
            if (!ready) android.os.SystemClock.sleep(50)
        }
        assertTrue("Editor activity did not gain focus", ready)
        scenario.onActivity { it.showEditProfileDialog(profile, manager) }
        inst.waitForIdleSync()
    }

    @Test fun changingClassicAddressesClearsInheritedIpv6() {
        val old = manager.loadProfiles().single { it.id == 1011L }
        detail("Cloudflare").use { scenario ->
            openEditor(scenario, old)
            onView(withText(old.primary)).inRoot(isDialog()).perform(scrollTo(), replaceText("192.0.2.55"))
            onView(withText(old.secondary!!)).inRoot(isDialog()).perform(scrollTo(), replaceText(""))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            inst.waitForIdleSync()
            val updated = awaitSaved("192.0.2.55")
            assertNull(updated.primaryV6)
            assertNull(updated.secondaryV6)
            assertNull(updated.secondary)
            assertTrue(updated.isCustom)
            assertTrue(manager.loadProfiles().contains(old))
            val attempts = mutableListOf<String>()
            ClassicDns(updated.primary, updated.primaryV6).exchange { ip, _ ->
                attempts.add(ip.hostAddress!!)
                byteArrayOf(1)
            }
            assertEquals(listOf("192.0.2.55"), attempts)
        }
    }

    @Test fun intentionalIpv6EditAndUnchangedBackupSurvive() {
        val old = manager.loadProfiles().single { it.id == 1011L }
        detail("Cloudflare").use { scenario ->
            openEditor(scenario, old)
            onView(withText(old.primaryV6!!)).inRoot(isDialog()).perform(scrollTo(), replaceText("2001:db8::55"))
            onView(withText(old.primary)).inRoot(isDialog()).perform(scrollTo(), replaceText("192.0.2.55"))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            val updated = awaitSaved("192.0.2.55")
            assertEquals("2001:db8::55", updated.primaryV6)
            assertEquals(old.secondaryV6, updated.secondaryV6)
        }
    }

    @Test fun nextAccountFeedsSpeedtestAndIsOnlyExportedOnce() {
        detail("NextDNS").use { scenario ->
            scenario.onActivity { it.findViewById<android.view.View>(R.id.btnAddProfile).performClick() }
            onView(isAssignableFrom(EditText::class.java)).inRoot(isDialog()).perform(scrollTo(), replaceText("demo23"))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            inst.waitForIdleSync()
        }
        val rows = BenchmarkProfiles.select(manager.loadProfiles(), true, true, true)
            .filter { it.primary.contains("demo23") }
        assertEquals(4, rows.size)
        assertEquals(setOf(DnsType.DOH, DnsType.DOH3, DnsType.DOQ, DnsType.DOT), rows.map { it.type }.toSet())
        assertEquals(4, rows.map { it.id }.distinct().size)
        val export = config.exportConfigSelective(includeSettings = false)
        assertEquals(1, Regex("demo23").findAll(export).count())
        config.importConfig(export)
        assertTrue(manager.loadProfiles().containsAll(rows))
        prefs.edit().putString(selection, Gson().toJson(rows.last())).commit()
        manager.deleteGenerated(rows.first())
        assertFalse(manager.loadProfiles().any { it.primary.contains("demo23") })
        assertFalse(prefs.contains(selection))
    }

    @Test fun resetClearsPersonalSelectionAndReconnectState() {
        val user = manager.loadProfiles().first().copy(id = 700004, isCustom = true)
        manager.addProfile(user)
        prefs.edit().putString(selection, Gson().toJson(user)).putBoolean("vpn_active", true).commit()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.findViewById<android.view.View>(R.id.rowImportExport).performClick()
                val restore = it.findViewById<android.view.View>(R.id.btnRestoreDns)
                assertTrue(restore.isShown)
                restore.performClick()
            }
            onView(withText(R.string.reset_all_confirm)).inRoot(isDialog()).check(matches(isDisplayed()))
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
            assertTrue(manager.loadProfiles().contains(user))
            scenario.onActivity { it.findViewById<android.view.View>(R.id.btnRestoreDns).performClick() }
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        }
        assertFalse(manager.loadProfiles().contains(user))
        assertFalse(prefs.contains(selection))
        assertFalse(prefs.getBoolean("vpn_active", true))
    }

    @Test fun importsImmediatelyMergeLocalDefaultsAndDescriptions() {
        val defaults = DnsProfile.getDefaultPresets()
        config.importConfig(config.exportConfigSelective())
        assertEquals(defaults, manager.storedProfiles())
        val legacy = defaults.filterNot { it.providerName in setOf("Gcore", "DNSForge") }
        config.importConfig(Gson().toJson(mapOf("profiles" to legacy)))
        assertEquals(defaults.size, manager.storedProfiles().size)
        assertEquals(defaults.toSet(), manager.storedProfiles().toSet())
    }

    @Test fun onlyPersonalProfilesCanBeDeleted() {
        val preset = manager.loadProfiles().first()
        manager.deleteProfile(preset.id)
        assertTrue(manager.loadProfiles().contains(preset))
        val personal = preset.copy(id = 700005, isCustom = true)
        manager.addProfile(personal)
        prefs.edit().putString(selection, Gson().toJson(personal)).commit()
        manager.deleteProfile(personal.id)
        assertFalse(manager.loadProfiles().contains(personal))
        assertFalse(prefs.contains(selection))
    }

    @Test fun addingSamplesKeepsExpandedRowsAndFocus() {
        inst.setInTouchMode(false)
        ActivityScenario.launch(DnsSpeedtestActivity::class.java).use { scenario ->
            scenario.onActivity {
                val sample = DnsSpeedtestActivity.SpeedResult("DNS", "Name", 30, "DoH")
                it.buildProviderPanel(listOf(sample))
                val panel = it.findViewById<LinearLayout>(R.id.layoutProviders)
                val header = panel.getChildAt(1)
                header.requestFocus()
                header.performClick()
                val details = panel.getChildAt(2) as LinearLayout
                val first = details.getChildAt(0)
                it.buildProviderPanel(listOf(sample, sample.copy(latency = null), sample.copy(provider = "Other")))
                assertSame(header, panel.getChildAt(1))
                assertTrue(header.hasFocus())
                assertSame(first, details.getChildAt(0))
                assertEquals(2, details.childCount)
                header.performClick()
                header.performClick()
                assertEquals(2, details.childCount)
            }
        }
    }

    private fun awaitSaved(primary: String): DnsProfile {
        val deadline = android.os.SystemClock.elapsedRealtime() + 5000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            manager.loadProfiles().singleOrNull { it.primary == primary }?.let { return it }
            android.os.SystemClock.sleep(30)
        }
        error("Profile edit did not complete")
    }
}
