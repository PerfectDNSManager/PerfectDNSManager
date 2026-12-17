package app.perfectdnsmanager.util

import java.net.InetAddress

/** Keep both IP families and alternative addresses, without using the VPN resolver. */
object BootstrapAddresses {
    /** Preserve IPv4 preference on dual-stack boxes. Respect an explicit IPv6 opt-out. */
    internal fun quic(addresses: List<InetAddress>, blockIpv6: Boolean): InetAddress? =
        addresses.firstOrNull { it is java.net.Inet4Address }
            ?: addresses.firstOrNull { !blockIpv6 && it is java.net.Inet6Address }

    fun resolve(networks: List<() -> List<InetAddress>>, fallbacks: List<() -> List<InetAddress>>): List<InetAddress> {
        for (lookup in networks + fallbacks) {
            val addresses = try { lookup().filter { !it.isAnyLocalAddress && !it.isMulticastAddress }.distinct() }
                catch (_: Exception) { emptyList() }
            if (addresses.isNotEmpty()) return addresses
        }
        return emptyList()
    }
}
