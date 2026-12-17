package app.perfectdnsmanager

import app.perfectdnsmanager.service.UnboundTransport
import java.net.Inet4Address
import java.net.Inet6Address
import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.*

class UnboundTransportTest {
    private fun answer(query: ByteArray): ByteArray = Message(query).apply {
        assertFalse(header.getFlag(Flags.RD.toInt()))
        assertEquals(Name.root, question.name)
        assertEquals(Type.NS, question.type)
        header.setFlag(Flags.QR.toInt())
        addRecord(NSRecord(Name.root, DClass.IN, 60, Name.fromString("a.root-servers.net.")), Section.ANSWER)
    }.toWire()

    @Test fun explicitBlockAndForwardingNeverSendRootQueries() {
        for (recursive in listOf(false, true)) {
            assertFalse(UnboundTransport.allowIpv6(recursive, true) { _, _ -> throw AssertionError("unexpected probe") })
        }
        assertTrue(UnboundTransport.allowIpv6(false, false) { _, _ -> throw AssertionError("unexpected probe") })
    }

    @Test fun unreachableIpv6WithWorkingIpv4UsesOnlyIpv4Transport() {
        val tried = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        assertFalse(UnboundTransport.allowIpv6(true, false) { address, query ->
            tried.add(address.hostAddress!!)
            if (address is Inet4Address) answer(query) else null
        })
        assertTrue(tried.size in 3..4)
    }

    @Test fun secondIpv6RootCanConfirmConnectivityWithoutIpv4() {
        val count = java.util.concurrent.atomic.AtomicInteger()
        assertTrue(UnboundTransport.allowIpv6(true, false) { address, query ->
            assertTrue(address is Inet6Address)
            if (count.incrementAndGet() == 1) null else answer(query)
        })
        assertEquals(2, count.get())
    }

    @Test fun unansweredProbesDoNotDisableIpv6OnAnUnknownNetwork() {
        assertTrue(UnboundTransport.allowIpv6(true, false) { _, _ -> null })
    }

    @Test fun malformedOrEmptyResponsesDoNotConfirmReachability() {
        assertFalse(UnboundTransport.allowIpv6(true, false) { address, query ->
            if (address is Inet6Address) byteArrayOf(1) else answer(query)
        })
        assertTrue(UnboundTransport.allowIpv6(true, false) { _, query ->
            Message(query).apply { header.setFlag(Flags.QR.toInt()) }.toWire()
        })
    }
}
