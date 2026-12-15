package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.data.ProfileCatalog
import app.perfectdnsmanager.data.UnboundMode
import app.perfectdnsmanager.service.DoH3Client
import app.perfectdnsmanager.service.UnboundBackend
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DnsTester
import app.perfectdnsmanager.util.DnsWire
import app.perfectdnsmanager.util.DohTransport
import app.perfectdnsmanager.util.Http
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xbill.DNS.Message
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.io.File
import java.net.InetAddress
import java.util.concurrent.Executors

/** Opt in with -e publicCatalog true on a VPN-free AVD. Never read user profiles.
 * The JSONL output records negative results too, including network-specific ISP DNS.
 */
@RunWith(AndroidJUnit4::class)
class ProviderCatalogInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val http by lazy { Http.withTimeouts(6, 6, 6) }
    private val domain = "example.com"

    private fun bothFamilies(exchange: (ByteArray) -> ByteArray?): Boolean {
        var success = true
        for (type in listOf(Type.A, Type.AAAA)) {
            val query = DnsWire.buildQuery(domain, 39000 + type).also { it[it.size - 3] = type.toByte() }
            val answer = exchange(query)
            if (answer == null || !DnsMessages.matches(query, answer) ||
                Message(answer).let { it.rcode != 0 || it.getSection(Section.ANSWER).none { rr -> rr.type == type } }
            ) success = false
        }
        return success
    }

    private fun probe(type: DnsType, endpoint: String): Boolean = when (type) {
        DnsType.DEFAULT -> bothFamilies { DnsWire.exchange(InetAddress.getByName(endpoint), it, 3000) }
        DnsType.DOH -> bothFamilies { DohTransport.exchange(http, endpoint, it) }
        DnsType.DOH3 -> DoH3Client().use { client -> bothFamilies { client.query(it, endpoint) } }
        DnsType.DOT -> DnsTester.measureDotLatency(endpoint, domain) != null
        DnsType.DOQ -> DnsTester.measureDoqLatency(endpoint, domain) != null
        DnsType.UNBOUND -> UnboundBackend.open(context, endpoint).use { bothFamilies(it::query) }
    }

    @Test fun allBuiltInResolvers() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("publicCatalog") == "true")
        val ids = args.getString("catalogIds")?.split(',')?.map { it.toLong() }?.toSet()
        val profiles = DnsProfile.getDefaultPresets().filter {
            !ProfileCatalog.isRetiredPreset(it) && !UnboundMode.isRecursive(it.primary) && (ids == null || it.id in ids)
        }
        require(profiles.isNotEmpty())
        val output = File(context.filesDir, "provider-catalog.jsonl")
        output.writeText("")
        val failures = mutableListOf<Long>()
        val pool = Executors.newFixedThreadPool(3)
        val native = Executors.newSingleThreadExecutor()
        try {
            val tasks = profiles.map { profile ->
                val executor = if (profile.type == DnsType.UNBOUND) native else pool
                executor.submit {
                    val fields = linkedMapOf("primary" to profile.primary, "secondary" to profile.secondary,
                        "primaryV6" to profile.primaryV6, "secondaryV6" to profile.secondaryV6)
                    for ((key, endpoint) in fields) {
                        if (endpoint.isNullOrBlank()) continue
                        val row = JSONObject().put("provider", profile.providerName).put("id", profile.id)
                            .put("name", profile.name).put("protocol", profile.type.name)
                            .put("field", key).put("operator", profile.isOperatorDns)
                        var passed = false
                        for (attempt in 1..2) {
                            row.put("attempts", attempt)
                            try {
                                if (probe(profile.type, endpoint)) {
                                    passed = true
                                    break
                                }
                            } catch (e: Exception) {
                                row.put("error", e.javaClass.simpleName)
                            }
                        }
                        row.put("passed", passed)
                        synchronized(output) {
                            output.appendText(row.toString() + "\n")
                            if (!passed && !profile.isOperatorDns && key == "primary") failures.add(profile.id)
                        }
                    }
                }
            }
            tasks.forEach { it.get() }
        } finally {
            pool.shutdownNow()
            native.shutdownNow()
        }
        assertTrue("Public DNS profiles without a valid response: $failures", failures.isEmpty())
    }
}
