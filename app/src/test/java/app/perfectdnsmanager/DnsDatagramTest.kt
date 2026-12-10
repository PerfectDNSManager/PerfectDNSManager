package app.perfectdnsmanager

import app.perfectdnsmanager.util.DnsDatagram
import app.perfectdnsmanager.util.DnsWire
import org.junit.Assert.*
import org.junit.Test

class DnsDatagramTest {
    private fun put(p: ByteArray, at: Int, n: Int) { p[at]=(n shr 8).toByte(); p[at+1]=n.toByte() }
    private fun packet(options: Int = 0): ByteArray {
        val q = DnsWire.buildQuery("example.com", 42)
        val h = 20 + options
        return ByteArray(h + 8 + q.size).also {
            it[0]=(0x40 + h/4).toByte(); it[9]=17
            put(it,2,it.size); put(it,h+2,53); put(it,h+4,8+q.size)
            q.copyInto(it,h+8)
        }
    }
    @Test fun acceptsWholeDatagramsWithOptionsAndDontFragment() {
        assertEquals(28,DnsDatagram.payloadOffset(packet()))
        val p=packet(12);put(p,6,0x4000)
        assertEquals(40,DnsDatagram.payloadOffset(p))
    }
    @Test fun dropsFragmentsAndInconsistentLengths() {
        for (flags in listOf(1,0x2000,0x2001,0x8000)) {
            val p=packet();put(p,6,flags);assertNull(DnsDatagram.payloadOffset(p))
        }
        val p=packet();put(p,2,p.size-1);assertNull(DnsDatagram.payloadOffset(p))
        val u=packet();put(u,24,u.size-21);assertNull(DnsDatagram.payloadOffset(u))
        for (size in 0 until packet().size) assertNull(DnsDatagram.payloadOffset(packet().copyOf(size)))
    }
    @Test fun dropsResponsesOversizeAndWrongPortsBeforeQueueing() {
        val p=packet();p[30]=0x81.toByte();assertNull(DnsDatagram.payloadOffset(p))
        val q=packet();put(q,32,2);assertNull(DnsDatagram.payloadOffset(q))
        val port=packet();put(port,22,443);assertNull(DnsDatagram.payloadOffset(port))
        val big=packet().copyOf(28+8193);put(big,2,big.size);put(big,24,big.size-20)
        assertNull(DnsDatagram.payloadOffset(big))
    }
}
