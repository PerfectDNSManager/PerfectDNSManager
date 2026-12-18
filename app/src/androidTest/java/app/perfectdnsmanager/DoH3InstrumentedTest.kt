package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.service.DoH3Client
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DnsWire
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DoH3InstrumentedTest {
    @Test fun encryptedQueriesReuseConnectionAndPreserveIds() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSpeedtest") == "true")
        val workers = Executors.newFixedThreadPool(2)
        try {
            DoH3Client(singleEndpoint = "h3://cloudflare-dns.com/dns-query").use { client ->
                // A/AAAA concurrently, then a second pair on the same connection.
                for (round in 0..1) {
                    val jobs = listOf(1, 28).map { type -> workers.submit<Boolean> {
                        val query = DnsWire.buildQuery("example.com", 40000 + round * 100 + type)
                            .also { it[it.size - 3] = type.toByte() }
                        val answer = client.query(query, "h3://cloudflare-dns.com/dns-query")
                        assertNotNull("HTTP/3 type=$type round=$round", answer)
                        assertTrue(DnsMessages.matches(query, answer!!))
                        assertEquals(0, answer[3].toInt() and 15)
                        assertTrue(org.xbill.DNS.Message(answer).getSection(org.xbill.DNS.Section.ANSWER).any { it.type == type })
                        true
                    } }
                    jobs.forEach { assertTrue(it.get(25, TimeUnit.SECONDS)) }
                }
            }
        } finally { workers.shutdownNow() }
    }

    @Test fun invalidUnreachableAndClosedClientsFailWithoutFallback() {
        val query = DnsWire.buildQuery("example.com", 41234)
        val client = DoH3Client()
        try {
            assertNull(client.query(query, "https://cloudflare-dns.com/dns-query"))
            val start = android.os.SystemClock.elapsedRealtime()
            assertNull(client.query(query, "h3://127.0.0.1:9/dns-query"))
            assertTrue("Unreachable peer must not hang", android.os.SystemClock.elapsedRealtime() - start < 12000)
        } finally { client.close() }
        assertNull(client.query(query, "h3://cloudflare-dns.com/dns-query"))
    }
}
