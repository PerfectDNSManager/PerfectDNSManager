package app.perfectdnsmanager

import app.perfectdnsmanager.util.DnsMessages
import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.*
import org.xbill.DNS.Record
import java.net.InetAddress

class DnsMessagesTest {
    private fun query(name: String = "short.example.", type: Int = Type.A): Message =
        Message.newQuery(Record.newRecord(Name.fromString(name), type, DClass.IN))
    private fun response(q: Message): Message = Message(q.toWire()).apply {
        header.setFlag(Flags.QR.toInt())
        addRecord(ARecord(q.question.name, DClass.IN, 60, InetAddress.getByName("192.0.2.10")), Section.ANSWER)
    }
    @Test fun upstreamFailurePreservesAAndAaaaQuestionsWithoutNegativeAnswers() {
        for (type in listOf(Type.A, Type.AAAA)) {
            val q = query(type = type)
            q.header.setFlag(Flags.AD.toInt())
            val wire = DnsMessages.serverFailure(q.toWire())!!
            val r = Message(wire)
            assertTrue(DnsMessages.matches(q.toWire(), wire))
            assertEquals(Rcode.SERVFAIL, r.rcode)
            assertEquals(0, r.header.getCount(Section.ANSWER))
            assertFalse(r.header.getFlag(Flags.AD.toInt()))
            assertTrue(r.header.getFlag(Flags.RD.toInt()))
        }
        assertNull(DnsMessages.serverFailure(byteArrayOf(1, 2)))
        assertNull(DnsMessages.serverFailure(response(query()).toWire()))
    }
    @Test fun rewrittenUpstreamFailureDoesNotInventCnameAnswers() {
        val original = query(type = Type.AAAA).toWire()
        val rewritten = DnsMessages.rewriteQuery(original, "destination.example.")!!
        val r = Message(DnsMessages.restoreResponse(DnsMessages.serverFailure(rewritten)!!, original)!!)
        assertEquals(Rcode.SERVFAIL, r.rcode)
        assertEquals(Message(original).question, r.question)
        assertEquals(0, r.header.getCount(Section.ANSWER))
    }
    @Test fun rejectsWrongIdQuestionTypeAndQueryPackets() {
        val q = query(); val r = response(q)
        assertTrue(DnsMessages.matches(q.toWire(), r.toWire()))
        r.header.id = (q.header.id + 1) and 65535
        assertFalse(DnsMessages.matches(q.toWire(), r.toWire()))
        val wrong = response(query("other.example.")); wrong.header.id = q.header.id
        assertFalse(DnsMessages.matches(q.toWire(), wrong.toWire()))
        val wrongType = response(query(type = Type.AAAA)); wrongType.header.id = q.header.id
        assertFalse(DnsMessages.matches(q.toWire(), wrongType.toWire()))
        assertFalse(DnsMessages.matches(q.toWire(), q.toWire()))
        assertFalse(DnsMessages.matches(q.toWire(), byteArrayOf(1, 2)))
    }
    @Test fun rewriteRetainsEdnsAndRebuildsCompressedCnames() {
        val original = query()
        original.addRecord(OPTRecord(1232, 0, 0), Section.ADDITIONAL)
        val rewritten = Message(DnsMessages.rewriteQuery(original.toWire(), "much-longer.destination.example")!!)
        assertNotNull(rewritten.opt)
        val upstream = response(rewritten)
        upstream.header.setFlag(Flags.AD.toInt())
        val target = Name.fromString("final.destination.example.")
        upstream.removeAllRecords(Section.ANSWER)
        upstream.addRecord(CNAMERecord(rewritten.question.name, DClass.IN, 60, target), Section.ANSWER)
        upstream.addRecord(ARecord(target, DClass.IN, 60, InetAddress.getByName("192.0.2.10")), Section.ANSWER)
        val result = Message(DnsMessages.restoreResponse(upstream.toWire(), original.toWire())!!)
        assertEquals(original.question, result.question)
        assertFalse(result.header.getFlag(Flags.AD.toInt()))
        assertEquals(3, result.header.getCount(Section.ANSWER))
        val answers = result.getSection(Section.ANSWER)
        assertEquals(rewritten.question.name, (answers[0] as CNAMERecord).target)
        assertEquals(target, (answers[1] as CNAMERecord).target)
        assertEquals(target, answers[2].name)
        assertNotNull(result.opt)
    }
    @Test fun rejectsOversizedQueriesAndForgedSectionCounts() {
        val q = query().toWire()
        val r = response(Message(q)).toWire()
        val oversized = q.copyOf(DnsMessages.MAX_BYTES + 1)
        assertFalse(DnsMessages.matches(oversized, r))
        assertNull(DnsMessages.rewriteQuery(oversized, "destination.example."))
        assertNull(DnsMessages.restoreResponse(r, oversized))
        assertNull(DnsMessages.restoreResponse(r.copyOf(DnsMessages.MAX_BYTES + 1), q))
        for (section in 0..3) {
            val forged = ByteArray(12)
            forged[4 + section * 2] = 0xff.toByte()
            forged[5 + section * 2] = 0xff.toByte()
            assertFalse(DnsMessages.matches(q, forged))
            assertNull(DnsMessages.serverFailure(forged))
        }
    }
    @Test fun rejectsTruncatedFrames() {
        try { DnsMessages.readFrame(byteArrayOf(0, 20, 1).inputStream()); fail() } catch (_: java.io.EOFException) {}
        try { DnsMessages.readFrame(byteArrayOf(0, 1, 0).inputStream()); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun quicBootstrapUsesIpv6OnSingleStackAndHonoursOptOut() {
        val v6 = InetAddress.getByName("2001:db8::1")
        val v4 = InetAddress.getByName("192.0.2.1")
        val bootstrap = app.perfectdnsmanager.util.BootstrapAddresses
        assertEquals(v4, bootstrap.quicCandidates(listOf(v6, v4), false).firstOrNull())
        assertEquals(v6, bootstrap.quicCandidates(listOf(v6), false).firstOrNull())
        assertNull(bootstrap.quicCandidates(listOf(v6), true).firstOrNull())
        for (address in listOf(v6, v4)) for (type in listOf(Type.AAAA, Type.A)) {
            val wire = query(type = type).toWire()
            val answer = DnsMessages.providerAnswer(wire, address)!!
            assertTrue(DnsMessages.matches(wire, answer))
            val msg = Message(answer)
            assertEquals(Rcode.NOERROR, msg.rcode)
            val records = msg.getSection(Section.ANSWER)
            when {
                type == Type.AAAA && address == v6 -> assertEquals(v6, (records.single() as AAAARecord).address)
                type == Type.A && address == v4 -> assertEquals(v4, (records.single() as ARecord).address)
                else -> assertTrue(records.isEmpty())
            }
        }
    }
}
