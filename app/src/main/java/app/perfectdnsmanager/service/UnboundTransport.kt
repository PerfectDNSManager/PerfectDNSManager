package app.perfectdnsmanager.service

import app.perfectdnsmanager.util.DnsWire
import java.net.InetAddress
import org.xbill.DNS.DClass
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Rcode
import org.xbill.DNS.Record
import org.xbill.DNS.Section
import org.xbill.DNS.Type

/** Selects the upstream transport only. IPv4 recursion can still return AAAA records. */
internal object UnboundTransport {
    // A and K, operated independently. https://www.iana.org/domains/root/servers
    private val ipv6Roots = listOf("2001:503:ba3e::2:30", "2001:7fd::1")
    private val ipv4Roots = listOf("198.41.0.4", "193.0.14.129")

    /** Called once on the VPN control thread before the tunnel is established. */
    fun allowIpv6(
        recursive: Boolean,
        disabled: Boolean,
        exchange: (InetAddress, ByteArray) -> ByteArray? = { ip, wire -> DnsWire.exchange(ip, wire, 600) }
    ): Boolean {
        if (disabled) return false
        if (!recursive) return true

        // A default route can exist even when IPv6 packets never leave the box.
        // Query only the root itself. No user name, provider or cached answer is involved.
        val query = Message.newQuery(Record.newRecord(Name.root, Type.NS, DClass.IN)).apply {
            header.unsetFlag(Flags.RD.toInt())
        }.toWire()
        fun reachable(address: String): Boolean {
            return try {
                // DnsWire checks the source, transaction ID and question.
                val wire = exchange(InetAddress.getByName(address), query) ?: return false
                val response = Message(wire)
                response.rcode == Rcode.NOERROR && response.getSection(Section.ANSWER).any {
                    it.name == Name.root && it.type == Type.NS && it.dClass == DClass.IN
                }
            } catch (_: Exception) { false }
        }
        // If both paths are inconclusive (e.g. network starting up), keep dual stack.
        return ipv6Roots.any(::reachable) || !ipv4Roots.any(::reachable)
    }
}
