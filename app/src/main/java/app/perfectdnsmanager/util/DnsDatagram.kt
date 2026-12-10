package app.perfectdnsmanager.util

/** Validate an entire TUN datagram before allocating or queuing upstream work. */
internal object DnsDatagram {
    fun payloadOffset(packet: ByteArray): Int? {
        fun u16(at: Int) = ((packet[at].toInt() and 255) shl 8) or (packet[at + 1].toInt() and 255)
        if (packet.size < 28 || (packet[0].toInt() and 0xf0) != 0x40) return null
        val header = (packet[0].toInt() and 15) * 4
        if (header < 20 || header + 8 > packet.size || packet[9].toInt() != 17) return null
        // No reassembly is implemented. A fragment must never become a DNS query.
        if (u16(6) and 0xbfff != 0 || u16(2) != packet.size) return null
        if (u16(header + 2) != 53 || u16(header + 4) != packet.size - header) return null
        val offset = header + 8
        if (packet.size - offset !in 12..DnsMessages.MAX_BYTES) return null
        // Only single-question queries, never responses, enter the forwarding pool.
        if (packet[offset + 2].toInt() and 0x80 != 0 || u16(offset + 4) != 1) return null
        return offset
    }
}
