package app.perfectdnsmanager

import android.content.Intent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsPrefilterRepository
import app.perfectdnsmanager.data.DnsType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OptionalFeaturesInstrumentedTest {
    @Test fun advancedEnginesRequireOptIn() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val prefs = context.getSharedPreferences("prefs", 0)
        val keys = listOf("advanced_features_enabled", "show_unbound_dns", "antidpi_enabled", DnsPrefilterRepository.PREFIX + "enabled")
        val before = keys.associateWith { if (prefs.contains(it)) prefs.getBoolean(it, false) else null }
        try {
            prefs.edit().apply { keys.forEach { remove(it) } }.commit()
            assertFalse(DnsProtocolVisibility.allowedTypes(prefs).contains(DnsType.UNBOUND))
            assertFalse(DnsPrefilterRepository(context).settings().enabled)
            val activity = inst.startActivitySync(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                inst.runOnMainSync {
                    val unbound = activity.findViewById<android.widget.CheckBox>(R.id.cbUnboundProfiles)
                    val worker = activity.findViewById<android.widget.CheckBox>(R.id.cbAntiDpi)
                    assertFalse(unbound.isShown)
                    val master = activity.findViewById<View>(R.id.rowAdvanced)
                    master.performClick()
                    assertTrue(unbound.isShown && worker.isShown)
                    assertFalse(unbound.isChecked || worker.isChecked)
                    unbound.performClick()
                    worker.performClick()
                    assertTrue(DnsType.UNBOUND in DnsProtocolVisibility.allowedTypes(prefs))
                    assertTrue(prefs.getBoolean("antidpi_enabled", false))
                    prefs.edit().putBoolean(DnsPrefilterRepository.PREFIX + "enabled", true).apply()
                    master.performClick()
                    assertFalse(DnsType.UNBOUND in DnsProtocolVisibility.allowedTypes(prefs))
                    assertFalse(prefs.getBoolean("antidpi_enabled", false))
                    assertFalse(DnsPrefilterRepository(context).settings().enabled)
                }
            } finally { inst.runOnMainSync { activity.finish() } }
        } finally {
            prefs.edit().apply { before.forEach { (key, value) -> if (value == null) remove(key) else putBoolean(key, value) } }.commit()
        }
    }
}
