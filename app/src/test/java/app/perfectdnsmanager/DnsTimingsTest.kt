package app.perfectdnsmanager
import app.perfectdnsmanager.util.DnsTimings
import org.junit.Assert.*
import org.junit.Test

class DnsTimingsTest {
    @Test fun connectionTimeAndRepeatRemainSeparate() {
        var requests = 0
        val samples = DnsTimings.sample({ true }) { if (++requests == 1) 90L else 12L }
        assertEquals(2, requests)
        assertEquals(90L, samples.score)
        assertEquals(12L, samples.next)
        assertEquals(35L, DnsTimings(null, 35L).score)
        assertNull(DnsTimings.failed.score)
    }

    @Test fun cancellationOrAClosedConnectionDoesNotEraseFirstResult() {
        var requests = 0
        assertEquals(1L, DnsTimings.sample({ false }) { (++requests).toLong() }.score)
        assertEquals(1, requests)
        val pair = DnsTimings.sample({ true }) { if (++requests == 2) 32L else error("closed") }
        assertEquals(DnsTimings(32L, null), pair)
    }
}
