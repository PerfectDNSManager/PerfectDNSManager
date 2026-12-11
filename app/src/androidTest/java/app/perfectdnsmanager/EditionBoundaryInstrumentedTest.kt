package app.perfectdnsmanager

import android.content.Intent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsPrefilterRepository
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.service.AntiDpiSession
import app.perfectdnsmanager.service.UnboundBackend
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditionBoundaryInstrumentedTest {
    @Test fun stalePreferencesCannotActivateAdvancedEnginesInLite() {
        assumeTrue(!BuildConfig.PDM_ADVANCED)
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val prefs = context.getSharedPreferences("prefs", 0)
        val keys = listOf("advanced_features_enabled", "show_unbound_dns", "antidpi_enabled", DnsPrefilterRepository.PREFIX + "enabled")
        val before = keys.associateWith { if (prefs.contains(it)) prefs.getBoolean(it, false) else null }
        try {
            prefs.edit().apply { keys.forEach { putBoolean(it, true) } }.commit()
            assertFalse(DnsProtocolVisibility.allowedTypes(prefs).contains(DnsType.UNBOUND))
            assertFalse(DnsPrefilterRepository(context).settings().enabled)
            DnsPrefilterRepository(context).load() // no optional asset may be accessed
            try { UnboundBackend.open(context, "unbound://one.one.one.one"); fail("Lite must reject Unbound") }
            catch (_: IllegalStateException) { }
            AntiDpiSession(context, {}, {}).use {
                try { it.start(true); fail("Lite must reject ByeDPI") }
                catch (_: IllegalStateException) { }
            }
            val activity = inst.startActivitySync(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                inst.runOnMainSync {
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.layoutAdvancedEdition).visibility)
                    assertEquals(R.id.btnSplitTunnel, activity.findViewById<View>(R.id.btnUrlRewrite).nextFocusDownId)
                }
            } finally { inst.runOnMainSync { activity.finish() } }
        } finally {
            prefs.edit().apply { before.forEach { (key, value) -> if (value == null) remove(key) else putBoolean(key, value) } }.commit()
        }
    }
}
