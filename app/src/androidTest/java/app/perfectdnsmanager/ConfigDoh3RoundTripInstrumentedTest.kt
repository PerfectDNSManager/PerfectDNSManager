package app.perfectdnsmanager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.ConfigManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class ConfigDoh3RoundTripInstrumentedTest {
    @Test fun preservesDoh3VisibilityWithoutChangingIpv6Default() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName.endsWith(".design"))
        val prefs = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val before = prefs.getBoolean("show_doh3_dns", false)
        val ipv6Before = prefs.getBoolean("disable_ipv6", false)
        val manager = ConfigManager(ctx)
        try {
            prefs.edit().putBoolean("show_doh3_dns", true).commit()
            val json = manager.exportConfigSelective(false, false, false, false, true)
            assertTrue(org.json.JSONObject(json).getJSONObject("settings").getBoolean("show_doh3_dns"))
            prefs.edit().putBoolean("show_doh3_dns", false).commit()
            manager.importConfig(json, false)
            assertFalse(prefs.getBoolean("show_doh3_dns", false))
            manager.importConfig(json)
            assertTrue(prefs.getBoolean("show_doh3_dns", false))
            manager.importConfig("""{"settings":{"show_doh3_dns":false}}""")
            assertFalse(prefs.getBoolean("show_doh3_dns", true))
            assertEquals(ipv6Before, prefs.getBoolean("disable_ipv6", false))
        } finally { prefs.edit().putBoolean("show_doh3_dns", before).commit() }
    }
}
