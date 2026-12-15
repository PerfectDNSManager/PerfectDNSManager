package app.perfectdnsmanager

import android.os.SystemClock
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.util.Http
import app.perfectdnsmanager.util.OoklaServer
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpeedtestAuditInstrumentedTest {
    @Test fun stoppingAndRestartingReleasesBackendPicker() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSpeedtest") == "true")
        ActivityScenario.launch(InternetSpeedtestActivity::class.java).use { scenario ->
            fun button(activity: InternetSpeedtestActivity, name: String) =
                activity.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(activity) as Button
            repeat(2) {
                scenario.onActivity {
                    assertTrue(button(it, "btnStartStop").performClick())
                    assertFalse(button(it, "btnBackend").isEnabled)
                }
                SystemClock.sleep(120)
                scenario.onActivity { assertTrue(button(it, "btnStartStop").performClick()) }
                val until = SystemClock.elapsedRealtime() + 6000
                var ready = false
                while (!ready && SystemClock.elapsedRealtime() < until) {
                    scenario.onActivity { ready = button(it, "btnBackend").isEnabled }
                    if (!ready) SystemClock.sleep(50)
                }
                assertTrue("Stop must release the picker", ready)
            }
        }
    }

    @Test fun liveOoklaSupportsTlsAfterCleartextRemoval() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSpeedtest") == "true")
        val client = Http.forSpeedTest(8)
        assertTrue(client.connectionSpecs.all { it.isTls })
        val request = Request.Builder().url("https://www.speedtest.net/api/js/servers?engine=js&limit=10")
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36").build()
        val servers = client.newCall(request).execute().use {
            assertTrue("Directory HTTP ${it.code}", it.isSuccessful)
            OoklaServer.parse(Http.readText(it.body))
        }
        assertTrue(servers.isNotEmpty())
        assertTrue(servers.any { server ->
            runCatching {
                val url = server.url.substringBeforeLast('/') + "/latency.txt"
                val ping = request.newBuilder().url(url).build()
                client.newCall(ping).execute().use { it.handshake != null && it.isSuccessful }
            }.getOrDefault(false)
        })
    }
}
