package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.service.DoH3Client
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DnsWire
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import java.io.File

@RunWith(AndroidJUnit4::class)
class Doh3CatalogInstrumentedTest {
    @Test fun publicCatalogThroughAndroidHttp3Transport() {
        val inst = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicH3Catalog") == "true")
        val builtins = InstrumentationRegistry.getArguments().getString("h3Builtins") == "true"
        val candidates = if (builtins) JSONArray().apply {
            app.perfectdnsmanager.data.DnsProfile.getDefaultPresets().filter { it.type == app.perfectdnsmanager.data.DnsType.DOH3 }.forEach {
                put(org.json.JSONObject().put("provider", it.providerName).put("endpoint", it.primary))
            }
        } else JSONArray(inst.context.assets.open("h3-candidates.json").bufferedReader().use { it.readText() })
        val results = JSONArray()
        for (i in 0 until candidates.length()) {
            val row = candidates.getJSONObject(i)
            val checks = JSONArray()
            DoH3Client().use { client ->
                for (type in listOf(1, 28)) {
                    val query = DnsWire.buildQuery("example.com", 42100 + type).also { it[it.size - 3] = type.toByte() }
                    val answer = client.query(query, row.getString("endpoint"))
                    val valid = answer != null && DnsMessages.matches(query, answer) && (answer[3].toInt() and 15) == 0 &&
                        org.xbill.DNS.Message(answer).getSectionArray(org.xbill.DNS.Section.ANSWER).any { it.type == type }
                    checks.put(org.json.JSONObject().put("type", type).put("passed", valid))
                }
            }
            row.put("checks", checks);results.put(row)
            File(inst.targetContext.filesDir, "h3-catalog-results.json").writeText(results.toString(2))
        }
        org.junit.Assert.assertEquals(candidates.length(), results.length())
        if (builtins) for (i in 0 until results.length()) {
            val row = results.getJSONObject(i)
            val checks = row.getJSONArray("checks")
            for (j in 0 until checks.length()) org.junit.Assert.assertTrue(row.getString("endpoint"), checks.getJSONObject(j).getBoolean("passed"))
        }
    }
}
