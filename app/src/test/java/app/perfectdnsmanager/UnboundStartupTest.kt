package app.perfectdnsmanager

import app.perfectdnsmanager.service.UnboundStartup
import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.DClass
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Rcode
import org.xbill.DNS.Section
import org.xbill.DNS.Type

class UnboundStartupTest {
    private fun response(code: Int, question: Boolean = false) = Message().apply {
        header.setFlag(Flags.QR.toInt())
        header.rcode = code
        if (question) addRecord(org.xbill.DNS.Record.newRecord(Name.root, Type.NS, DClass.IN), Section.QUESTION)
    }.toWire()

    private val failure = response(Rcode.SERVFAIL)
    private val answer = response(Rcode.NOERROR, question = true)

    @Test fun onlyFirstFastEmptyFailureGetsOneMoreLookup() {
        val startup = UnboundStartup(true)
        var calls = 0
        val pauses = mutableListOf<Long>()
        val result = startup.resolve({ 0L }, { pauses.add(it) }) { if (++calls == 1) failure else answer }
        assertSame(answer, result)
        assertEquals(2, calls)
        assertEquals(listOf(350L), pauses)
        assertSame(failure, startup.resolve({ error("not cold") }, { error("unexpected pause") }) { failure })
    }

    @Test fun persistentFailureCannotLoop() {
        var calls = 0
        assertSame(failure, UnboundStartup(true).resolve({ 0L }, {}) { calls++; failure })
        assertEquals(2, calls)
    }

    @Test fun forwardingAndOrdinaryResponsesAreNeverRetried() {
        val cases = listOf(null, answer, response(Rcode.NXDOMAIN), response(Rcode.SERVFAIL, question = true),
            failure.copyOf(11), failure.clone().apply { this[2] = 0 }, failure.clone().apply { this[5] = 1 })
        for (packet in cases) {
            assertSame(packet, UnboundStartup(true).resolve({ 0L }, { error("unexpected pause") }) { packet })
        }
        assertSame(failure, UnboundStartup(false).resolve({ error("forwarder") }, { error("unexpected pause") }) { failure })
    }

    @Test fun slowFailureDoesNotDoubleTheTimeout() {
        var time = 0L
        assertSame(failure, UnboundStartup(true).resolve({ time }, { error("unexpected pause") }) {
            time = 20_000L
            failure
        })
    }
}
