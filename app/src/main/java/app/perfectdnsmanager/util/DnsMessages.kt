package app.perfectdnsmanager.util

import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import org.xbill.DNS.ARecord
import org.xbill.DNS.AAAARecord
import org.xbill.DNS.Type
import org.xbill.DNS.DClass
import org.xbill.DNS.CNAMERecord
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Record
import org.xbill.DNS.Section

/** Parse and serialize complete DNS messages, including compression and EDNS. */
object DnsMessages {
    const val MAX_BYTES = 8192

    fun readFrame(input: java.io.InputStream): ByteArray {
        val data = java.io.DataInputStream(input)
        val size = data.readUnsignedShort()
        require(size in 12..MAX_BYTES) { "Invalid DNS frame length" }
        return ByteArray(size).also { data.readFully(it) }
    }

    fun matches(query: ByteArray, response: ByteArray): Boolean = try {
        if (query.size !in 12..MAX_BYTES || response.size !in 12..MAX_BYTES) false else {
            val q = Message(query); val r = Message(response)
            !q.header.getFlag(Flags.QR.toInt()) && r.header.getFlag(Flags.QR.toInt()) &&
                q.header.id == r.header.id && q.header.opcode == r.header.opcode &&
                q.header.getCount(Section.QUESTION) == 1 && r.header.getCount(Section.QUESTION) == 1 &&
                q.question == r.question
        }
    } catch (_: Exception) { false }

    private fun responseTo(query: ByteArray): Message {
        require(query.size in 12..MAX_BYTES)
        val request = Message(query)
        require(!request.header.getFlag(Flags.QR.toInt()) && request.header.getCount(Section.QUESTION) == 1)
        val response = Message(request.header.id)
        response.header.opcode = request.header.opcode
        response.header.setFlag(Flags.QR.toInt())
        response.header.setFlag(Flags.RA.toInt())
        if (request.header.getFlag(Flags.RD.toInt())) response.header.setFlag(Flags.RD.toInt())
        response.addRecord(request.question, Section.QUESTION)
        return response
    }

    /** Explicit upstream failure, never an empty success (which would suppress AAAA). */
    fun serverFailure(query: ByteArray): ByteArray? = try {
        responseTo(query).apply { header.rcode = org.xbill.DNS.Rcode.SERVFAIL }.toWire(MAX_BYTES)
    } catch (_: Exception) { null }

    /** Only for the QUIC resolver hostname. A different family receives NODATA. */
    internal fun providerAnswer(query: ByteArray, address: InetAddress): ByteArray? = try {
        val response = responseTo(query)
        val q = response.question
        if (q.dClass == DClass.IN) {
            val record = when {
                q.type == Type.A && address is Inet4Address -> ARecord(q.name, DClass.IN, 60, address)
                q.type == Type.AAAA && address is Inet6Address -> AAAARecord(q.name, DClass.IN, 60, address)
                else -> null
            }
            if (record != null) response.addRecord(record, Section.ANSWER)
        }
        response.toWire(MAX_BYTES)
    } catch (_: Exception) { null }

    fun rewriteQuery(query: ByteArray, domain: String): ByteArray? = try {
        require(query.size in 12..MAX_BYTES)
        val m = Message(query)
        require(m.header.getCount(Section.QUESTION) == 1 && m.tsig == null && !m.isSigned)
        val q = m.question
        m.removeAllRecords(Section.QUESTION)
        m.addRecord(Record.newRecord(Name.fromString(domain, Name.root), q.type, q.dClass), Section.QUESTION)
        m.toWire(MAX_BYTES)
    } catch (_: Exception) { null }

    fun restoreResponse(response: ByteArray, originalQuery: ByteArray): ByteArray? = try {
        require(response.size in 12..MAX_BYTES && originalQuery.size in 12..MAX_BYTES)
        val m = Message(response); val q = Message(originalQuery).question
        require(m.header.getCount(Section.QUESTION) == 1 && m.tsig == null && !m.isSigned)
        val target = m.question.name
        m.removeAllRecords(Section.QUESTION); m.addRecord(q, Section.QUESTION)
        m.header.unsetFlag(Flags.AD.toInt()) // Local aliases have not been DNSSEC authenticated.
        if (target != q.name && m.rcode == org.xbill.DNS.Rcode.NOERROR) {
            val answers = m.getSection(Section.ANSWER).toList()
            m.removeAllRecords(Section.ANSWER)
            m.addRecord(CNAMERecord(q.name, q.dClass, 60, target), Section.ANSWER)
            answers.forEach { m.addRecord(it, Section.ANSWER) }
        }
        m.toWire(MAX_BYTES)
    } catch (_: Exception) { null }
}
