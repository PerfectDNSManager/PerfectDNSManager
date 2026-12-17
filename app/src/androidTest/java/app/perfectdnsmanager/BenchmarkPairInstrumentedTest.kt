package app.perfectdnsmanager

import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.BenchmarkProfiles
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.util.DnsTester
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class BenchmarkPairInstrumentedTest {
    @Test fun recordFirstAndRepeatForEachProtocol() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSpeedtest") == "true")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val samples = listOf(DnsType.DEFAULT to "1.1.1.1", DnsType.DOH to "https://cloudflare-dns.com/dns-query",
            DnsType.DOH to "https://gcoredns.com/dns-query", DnsType.DOT to "one.one.one.one",
            DnsType.DOQ to "quic://p0.freedns.controld.com", DnsType.DOH3 to "h3://cloudflare-dns.com/dns-query")
        var valid = 0
        File(ctx.filesDir, "pdm-pairs.jsonl").bufferedWriter().use { out ->
            for ((type, endpoint) in samples) {
                val profile = DnsProfile(providerName = "Test", name = "Test", type = type, primary = endpoint)
                val pair = DnsTester.benchmark(BenchmarkProfiles.Target(profile, endpoint, "Test")) { false }
                if (pair.score != null) valid++
                assertEquals(pair.first ?: pair.next, pair.score)
                out.appendLine(JSONObject().put("type", type.name).put("endpoint", endpoint)
                    .put("first", pair.first ?: JSONObject.NULL).put("next", pair.next ?: JSONObject.NULL).toString())
                out.flush()
            }
        }
        assertTrue("No public DNS response", valid > 0)
    }
}
