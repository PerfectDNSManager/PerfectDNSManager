package app.perfectdnsmanager
import android.content.Context
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.data.AppVariant
import app.perfectdnsmanager.service.UpdateManager
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
@RunWith(AndroidJUnit4::class)
class UpdateChannelInstrumentedTest {
    @Test fun settingsOffersSeparateApplicationsAndMarksCurrentOne() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val current = AppVariant(BuildConfig.PDM_EDITION, BuildConfig.PDM_CHANNEL)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.view.View>(R.id.rowAbout).performClick()
                val rows = listOf(R.id.btnInstallLiteStable to AppVariant("lite","stable"),
                    R.id.btnInstallLiteBeta to AppVariant("lite","beta"),
                    R.id.btnInstallAdvancedStable to AppVariant("advanced","stable"),
                    R.id.btnInstallAdvancedBeta to AppVariant("advanced","beta"))
                rows.forEach { (id, variant) -> assertEquals(variant != current, activity.findViewById<Button>(id).isEnabled) }
                assertEquals(current.packageName(BuildConfig.DEBUG),activity.packageName)
                val enabled = rows.filter { it.second != current }.map { activity.findViewById<Button>(it.first) }
                enabled.forEach { assertTrue(it.isShown) }
                enabled.zipWithNext().forEach { (first, next) -> assertEquals(next.id,first.nextFocusDownId) }
            }
        }
    }
    @Test fun adbHelpUsesThisApplicationsPackage() {
        ActivityScenario.launch(HowToActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val text = activity.findViewById<android.widget.TextView>(R.id.tvFirestickInstructions).text.toString()
                assertTrue(text.contains("pm grant ${activity.packageName} android.permission.WRITE_SECURE_SETTINGS"))
            }
        }
    }
    @Test fun legacyBetaPreferenceCannotRedirectAutomaticUpdates() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("prefs",Context.MODE_PRIVATE)
        try {
            for (legacy in listOf(false,true)) {
                prefs.edit().putBoolean("beta_updates_enabled",legacy).commit()
                val latch = CountDownLatch(1)
                var url = ""
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    url = chain.request().url.toString(); latch.countDown()
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(404).message("fixture")
                        .body("{}".toResponseBody()).build()
                }.build()
                val manager = UpdateManager(ctx)
                UpdateManager::class.java.getDeclaredField("http\$delegate").apply { isAccessible=true; set(manager,lazyOf(client)) }
                manager.checkForUpdateGitHub("PerfectDNSManager/PerfectDNSManager",BuildConfig.VERSION_NAME)
                assertTrue(latch.await(10,TimeUnit.SECONDS))
                assertTrue(url.endsWith("/releases/tags/"+AppVariant(BuildConfig.PDM_EDITION,BuildConfig.PDM_CHANNEL).tag))
                client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()
            }
        } finally { prefs.edit().remove("beta_updates_enabled").commit() }
    }
}
