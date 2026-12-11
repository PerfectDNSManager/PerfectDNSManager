package app.perfectdnsmanager
import app.perfectdnsmanager.util.DnsWire
import app.perfectdnsmanager.util.ShareLinks
import org.junit.Assert.*
import org.junit.Test
class AuditBoundaryTest {
    @Test fun dnsAcceptsMaximumWireNameAndRejectsOversize() {
        val maximum = listOf("a".repeat(63), "b".repeat(63), "c".repeat(63), "d".repeat(61)).joinToString(".")
        assertEquals(253, maximum.length)
        assertEquals(255, DnsWire.encodeQName(maximum).size)
        assertArrayEquals(DnsWire.encodeQName(maximum), DnsWire.encodeQName("$maximum."))
        for (invalid in listOf(maximum + "x", "a".repeat(64) + ".example")) {
            try { DnsWire.encodeQName(invalid); fail("Oversized name accepted") } catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun partialResolverOverlapIsNeverReportedClean() {
        fun compare(before: Set<String>, after: Set<String>) = app.perfectdnsmanager.util.DnsLeakTester.hasResolverOverlap(before, after)
        assertEquals(true, compare(setOf("1.1.1.1"), setOf("1.1.1.1", "8.8.8.8")))
        assertEquals(true, compare(setOf("1.1.1.1"), setOf("1.1.1.1")))
        assertEquals(false, compare(setOf("1.1.1.1"), setOf("8.8.8.8")))
        assertNull(compare(emptySet(), setOf("8.8.8.8")))
        assertNull(compare(setOf("1.1.1.1"), emptySet()))
    }
    @Test fun uploadedShareUrlsStayOnKnownOrigin() {
        assertEquals("https://beta.perfectdnsmanager.app/d/abc123" to "https://beta.perfectdnsmanager.app/r/abc123",
            ShareLinks.uploadUrls("abc123", "https://beta.perfectdnsmanager.app"))
        for ((code, origin) in listOf("../evil" to "https://perfectdnsmanager.app", "abc123" to "https://evil.example",
            "abc123" to "https://perfectdnsmanager.app@evil.example", "abc123" to "http://perfectdnsmanager.app",
            "abc123" to "https://perfectdnsmanager.app/path")) {
            try { ShareLinks.uploadUrls(code, origin); fail("Invalid share origin accepted") } catch (_: IllegalArgumentException) {}
        }
    }
}
