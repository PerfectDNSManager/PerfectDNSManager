package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsRewriteRule
import app.perfectdnsmanager.data.DnsRewriteRepository
import app.perfectdnsmanager.util.SecureReportBuilder
import app.perfectdnsmanager.util.UrlBlockingTester
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaintenanceInstrumentedTest {
    @Test fun invalidPersonalProfilesStayOnDiskButNeverReenterSelectionCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = app.perfectdnsmanager.data.ProfileManager(context)
        val prefs = context.getSharedPreferences("dns_profiles_v2", android.content.Context.MODE_PRIVATE)
        val original = prefs.getString("profiles", null)
        val valid = app.perfectdnsmanager.data.DnsProfile.getDefaultPresets().first()
        val hidden = valid.copy(id = 900001, isCustom = true, primary = "invalid endpoint")
        try {
            prefs.edit().putString("profiles", com.google.gson.Gson().toJson(listOf(valid, hidden))).commit()
            assertEquals(app.perfectdnsmanager.data.DnsProfile.getDefaultPresets(), manager.loadProfiles())
            manager.addProfile(valid.copy(id = 900002, isCustom = true))
            assertFalse(manager.loadProfiles().any { it.id == hidden.id })
            val stored = com.google.gson.JsonParser.parseString(prefs.getString("profiles", "[]")).asJsonArray
            assertEquals(1, stored.count { it.asJsonObject.get("id").asLong == hidden.id })
        } finally {
            manager.resetAll()
            prefs.edit().apply { if (original == null) remove("profiles") else putString("profiles", original) }.commit()
        }
    }
    @Test fun disablingAllRulesPreservesOrderAndHandlesDuplicateLegacyIds() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("dns_rewrite_rules", 0)
        val before = prefs.getString("rules", null)
        val repo = DnsRewriteRepository(ctx)
        try {
            val rules = List(256) { DnsRewriteRule(0, "host$it.example", "target.example", it % 2 == 0) }
            prefs.edit().putString("rules", com.google.gson.Gson().toJson(rules)).commit()
            assertTrue(repo.disableAll())
            val repaired = repo.getAllRules()
            assertEquals(256, repaired.map { it.id }.distinct().size)
            assertEquals(rules.map { it.copy(isEnabled = false) }, repaired.map { it.copy(id = 0L) })
            assertFalse(repo.disableAll())
        } finally { prefs.edit().putString("rules", before).commit() }
    }

    @Test fun persistedProfileFieldNamesSurviveOptimization() {
        val json = """{"id":123,"providerName":"Custom","name":"Legacy","type":"DOH","primary":"https://example.com/dns-query","isCustom":true}"""
        val gson = com.google.gson.Gson()
        val profile = gson.fromJson(json, app.perfectdnsmanager.data.DnsProfile::class.java)
        assertEquals("Legacy",profile.name)
        assertEquals(app.perfectdnsmanager.data.DnsType.DOH,profile.type)
        assertEquals("https://example.com/dns-query",profile.primary)
        val output = com.google.gson.JsonParser.parseString(gson.toJson(profile)).asJsonObject
        assertEquals("Legacy",output.get("name").asString)
        assertEquals("DOH",output.get("type").asString)
        assertTrue(output.get("isCustom").asBoolean)
    }

    @Test fun reportRespectsOptionalSectionsAndSnapshot() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val answer = UrlBlockingTester.ResolutionResult(null, UrlBlockingTester.Status.UNKNOWN, null)
        val results = listOf("one.example", "two.example").map { UrlBlockingTester.BlockingResult(it, answer, answer) }
        val snapshot=SecureReportBuilder.Snapshot("PRIVATE_CARRIER","192.0.2.1","2001:db8::1","PRIVATE_DNS","PRIVATE_PROFILE","TEST_KERNEL",results,null,null,null,"192.0.2.2","TEST_WIFI",0L)
        val builder=SecureReportBuilder(context,snapshot)
        val minimal=builder.build(false,false,false,false,false)
        for(secret in listOf("PRIVATE_CARRIER","192.0.2.1","2001:db8::1","PRIVATE_DNS","PRIVATE_PROFILE","TEST_KERNEL"))assertFalse(minimal.contains(secret))
        val blocking = builder.build(false, false, false, true, false)
        for (result in results) {
            assertFalse(minimal.contains(result.domain))
            assertTrue(blocking.contains(result.domain))
        }
        val device=builder.build(false,false,false,false,true)
        assertTrue(device.contains("TEST_KERNEL"));assertFalse(device.contains("PRIVATE_CARRIER"))
        val network=builder.build(true,false,false,false,false)
        assertTrue(network.contains("PRIVATE_PROFILE"));assertTrue(network.contains("2001:db8::1"));assertFalse(network.contains("TEST_KERNEL"))
    }
}
