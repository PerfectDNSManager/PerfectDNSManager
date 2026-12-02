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
import java.io.File

/** Run in a fresh process on a disposable emulator: seeds profile preferences. */
@RunWith(AndroidJUnit4::class)
class EditionAuditInstrumentedTest {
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

    @Test fun signedApkMustMatchEdition() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val verify = UpdateManager::class.java.getDeclaredMethod("verifyApkSignature", File::class.java).apply { isAccessible = true }
        assertEquals(true, verify.invoke(manager, File(ctx.applicationInfo.sourceDir)))
        val foreign = InstrumentationRegistry.getArguments().getString("foreignEditionApk")
        assertNotNull("Pass an APK from the other edition, signed with the same test key", foreign)
        assertEquals(false, verify.invoke(manager, File(foreign!!)))
    }

    @Test fun assetSelectionNeverFallsBackToAnotherApk() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UpdateManager(ctx)
        val pick = UpdateManager::class.java.getDeclaredMethod("pickAsset", JSONArray::class.java, String::class.java).apply { isAccessible = true }
        val name = EditionUpdatePolicy(BuildConfig.PDM_EDITION).asset(true)
        val foreign = JSONArray("""[{"name":"PerfectDNSManager-latest-beta.apk","browser_download_url":"https://github.com/wrong.apk","size":42}]""")
        assertNull((pick.invoke(manager, foreign, name) as Pair<*, *>).first)
        foreign.put(org.json.JSONObject().put("name", name).put("browser_download_url", "https://github.com/right.apk").put("size", 123))
        assertEquals("https://github.com/right.apk", (pick.invoke(manager, foreign, name) as Pair<*, *>).first)
    }
}
