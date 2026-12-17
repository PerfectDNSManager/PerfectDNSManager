package app.perfectdnsmanager
import android.content.Context
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.data.UpdateChannel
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
    @Test fun betaSwitchIsReachableAndPersistsAcrossRecreation() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val before = UpdateChannel.betaEnabled(prefs)
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val about = activity.findViewById<android.view.View>(R.id.rowAbout)
                    about.performClick()
                    val toggle = activity.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchBetaUpdates)
                    assertTrue(toggle.isShown && toggle.isEnabled)
                    assertEquals(about.id, toggle.nextFocusUpId)
                    assertEquals(R.id.btnCheckForUpdate, toggle.nextFocusDownId)
                    assertEquals(toggle.id, activity.findViewById<Button>(R.id.btnCheckForUpdate).nextFocusUpId)
                    assertEquals(before, toggle.isChecked)
                    toggle.performClick()
                    assertEquals(!before, UpdateChannel.betaEnabled(prefs))
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    activity.findViewById<android.view.View>(R.id.rowAbout).performClick()
                    val toggle = activity.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchBetaUpdates)
                    assertEquals(!before, toggle.isChecked)
                }
            }
        } finally { prefs.edit().putBoolean(UpdateChannel.BETA_PREF, before).commit() }
    }

    @Test fun importAndAboutInflateOnceAndKeepResetOutOfTheFirstFocusPosition() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fun view(id: Int) = activity.findViewById<android.view.View>(id)
                val header = view(R.id.rowImportExport)
                val support = view(R.id.btnSupportAbout)
                assertNull(view(R.id.btnExportConfig))
                assertNull(view(R.id.btnCheckForUpdate))
                assertEquals(support.id, header.nextFocusDownId)
                header.performClick()
                val export = view(R.id.btnExportConfig)
                assertTrue(export.isShown)
                assertEquals(export.id, header.nextFocusDownId)
                assertEquals(header.id, export.nextFocusUpId)
                assertEquals(R.id.btnResetApp, support.nextFocusUpId)
                header.performClick()
                assertFalse(export.isShown)
                assertEquals(header.id, support.nextFocusUpId)
                header.performClick()
                assertSame(export, view(R.id.btnExportConfig))
                val about = view(R.id.rowAbout)
                about.performClick()
                val check = view(R.id.btnCheckForUpdate)
                assertTrue(check.isShown)
                about.performClick()
                assertFalse(check.isShown)
                about.performClick()
                assertSame(check, view(R.id.btnCheckForUpdate))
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
    @Test fun onlyOptedInUsersAlsoCheckBeta() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("prefs",Context.MODE_PRIVATE)
        val before = UpdateChannel.betaEnabled(prefs)
        try {
            for (enabled in listOf(false,true)) {
                prefs.edit().putBoolean(UpdateChannel.BETA_PREF,enabled).commit()
                val latch = CountDownLatch(if (enabled) 2 else 1)
                val paths = java.util.concurrent.CopyOnWriteArrayList<String>()
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    paths.add(chain.request().url.encodedPath.substringAfter("/releases/"))
                    latch.countDown()
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(404).message("fixture")
                        .body("{}".toResponseBody()).build()
                }.build()
                val manager = UpdateManager(ctx)
                UpdateManager::class.java.getDeclaredField("http\$delegate").apply { isAccessible=true; set(manager,lazyOf(client)) }
                manager.checkForUpdateGitHub("PerfectDNSManager/PerfectDNSManager",BuildConfig.VERSION_NAME)
                assertTrue(latch.await(10,TimeUnit.SECONDS))
                assertEquals(if (enabled) listOf("latest","tags/latest-beta") else listOf("latest"), paths.sorted())
                client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()
            }
        } finally { prefs.edit().putBoolean(UpdateChannel.BETA_PREF, before).commit() }
    }
}
