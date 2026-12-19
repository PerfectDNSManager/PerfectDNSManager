package app.perfectdnsmanager.util

import java.net.InetAddress

/** Keep both IP families and alternative addresses, without using the VPN resolver. */
object BootstrapAddresses {
    /** A second DoT measurement after a failed connection should try another
     * address of the same host. Preserve a retry for single-address hosts. */
    internal fun dotCandidate(
        addresses: List<InetAddress>, allowIpv6: Boolean, tried: InetAddress?
    ): InetAddress? {
        val eligible = addresses.filter { allowIpv6 || it is java.net.Inet4Address }
        return eligible.firstOrNull { it != tried && it is java.net.Inet4Address }
            ?: eligible.firstOrNull { it != tried }
            ?: eligible.firstOrNull()
    }

    /** Prefer IPv4 on dual-stack boxes. Try a routed alternative family first
     * when available, otherwise the next IP of the same provider. */
    internal fun quicCandidates(
        addresses: List<InetAddress>, blockIpv6: Boolean, failed: InetAddress? = null
    ): List<InetAddress> {
        val allowed = addresses.filter { it is java.net.Inet4Address || !blockIpv6 }.distinct()
        val preferred = allowed.firstOrNull { it is java.net.Inet4Address } ?: allowed.firstOrNull()
            ?: return emptyList()
        val first = failed ?: preferred
        val alternate = allowed.firstOrNull { it.javaClass != first.javaClass }
            ?: allowed.firstOrNull { it != first }
        return if (failed == null) listOfNotNull(preferred, alternate)
            else listOfNotNull(alternate, failed.takeIf { it in allowed })
    }

    fun resolve(networks: List<() -> List<InetAddress>>, fallbacks: List<() -> List<InetAddress>>): List<InetAddress> {
        for (lookup in networks + fallbacks) {
            val addresses = try { lookup().filter { !it.isAnyLocalAddress && !it.isMulticastAddress }.distinct() }
                catch (_: Exception) { emptyList() }
            if (addresses.isNotEmpty()) return addresses
        }
        return emptyList()
    }
}
