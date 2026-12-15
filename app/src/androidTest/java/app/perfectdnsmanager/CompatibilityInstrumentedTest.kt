package app.perfectdnsmanager

import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.service.UpdateManager
import com.google.gson.JsonParser
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run in a fresh process on a disposable emulator: seeds profile preferences. */
@RunWith(AndroidJUnit4::class)
class CompatibilityInstrumentedTest {
    @Test fun installedManifestKeepsVpnAndUpdatesPrivate() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = ctx.packageManager
        val flags = android.content.pm.PackageManager.GET_SERVICES or
            android.content.pm.PackageManager.GET_PERMISSIONS or android.content.pm.PackageManager.GET_PROVIDERS
        val info = pm.getPackageInfo(ctx.packageName, flags)
        val vpn = requireNotNull(info.services).single { it.name == "app.perfectdnsmanager.service.DnsVpnService" }
        assertFalse(vpn.exported)
        assertEquals(android.Manifest.permission.BIND_VPN_SERVICE, vpn.permission)
        assertFalse(android.Manifest.permission.BIND_VPN_SERVICE in requireNotNull(info.requestedPermissions))
        assertEquals(0, ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
        val files = requireNotNull(info.providers).single { it.authority == ctx.packageName + ".provider" }
        assertFalse(files.exported)
        assertTrue(files.grantUriPermissions)
    }


    @Test fun unsupportedProfileSurvivesEditsAndRestoringDefaults() {
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("dns_profiles_v2", Context.MODE_PRIVATE)
        val raw = """[{"id":900001,"providerName":"Future","name":"Personal","type":"FUTURE_PROTOCOL","primary":"future://resolver","isCustom":true,"futureOption":{"keep":true}}]"""
        prefs.edit().putString("profiles", raw).commit()
        val manager = ProfileManager(ctx)
        try {
            assertFalse(manager.loadProfiles().any { it.id == 900001L })
            val custom = manager.loadProfiles().first().copy(id = 900002, isCustom = true)
            manager.addProfile(custom)
            manager.updateProfile(custom.copy(name = "Edited"))
            manager.deleteProfile(custom.id)
            manager.restoreDefaults()
            val saved = JsonParser.parseString(prefs.getString("profiles", "[]")).asJsonArray
                .map { it.asJsonObject }.single { it.get("id").asLong == 900001L }
            assertEquals("FUTURE_PROTOCOL", saved.get("type").asString)
            assertTrue(saved.getAsJsonObject("futureOption").get("keep").asBoolean)
            assertFalse(manager.loadProfiles().any { it.id == 900001L })
        } finally { manager.resetAll() }
    }

    @Test fun assetSelectionNeverFallsBackToAnotherApk() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val pick = UpdateManager::class.java.getDeclaredMethod("pickAsset", JSONArray::class.java, String::class.java).apply { isAccessible = true }
        val name = UpdateChannel.BETA.asset
        val foreign = JSONArray("""[{"name":"PerfectDNSManager-Lite-latest-beta.apk","browser_download_url":"https://github.com/wrong.apk","size":42}]""")
        assertNull((pick.invoke(manager, foreign, name) as Pair<*, *>).first)
        foreign.put(org.json.JSONObject().put("name", name).put("browser_download_url", "https://github.com/right.apk").put("size", 123))
        assertEquals("https://github.com/right.apk", (pick.invoke(manager, foreign, name) as Pair<*, *>).first)
    }
}
