package app.perfectdnsmanager

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.service.DnsVpnService
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelectedProfileRecoveryInstrumentedTest {
    @Test fun unsupportedSelectionDoesNotCrashOrReconnectAndStaysRecoverable() {
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val inst = InstrumentationRegistry.getInstrumentation()
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("settings put global private_dns_mode off")).use { it.readBytes() }
        val prefs = inst.targetContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val original = prefs.getString("selected_profile_json", null)
        val raw = """{"id":900003,"providerName":"Future","name":"Personal","type":"FUTURE_PROTOCOL","primary":"future://resolver","isCustom":true}"""
        try {
            for (savedActive in listOf(false, true)) {
                prefs.edit().putString("selected_profile_json", raw).putBoolean("vpn_active", savedActive).commit()
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        val field = MainActivity::class.java.getDeclaredField("selectedProfile").apply { isAccessible = true }
                        assertNull(field.get(activity))
                        assertFalse(DnsVpnService.isVpnRunning)
                        assertEquals(raw, prefs.getString("selected_profile_json", null))
                    }
                }
            }
        } finally {
            prefs.edit().apply { if (original == null) remove("selected_profile_json") else putString("selected_profile_json", original) }
                .putBoolean("vpn_active", false).commit()
        }
    }
}
