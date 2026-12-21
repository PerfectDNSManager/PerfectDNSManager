package app.perfectdnsmanager.util

import java.net.InetAddress

/** Only the two attempts of one benchmark share these addresses. */
internal class DotProbe(
    private val allowIpv6: Boolean,
    private val physical: () -> List<InetAddress>,
    private val system: () -> List<InetAddress>
) {
    private var alternate: InetAddress? = null

    fun select(): InetAddress? {
        // A second name lookup can fail even when we already have a usable alternate.
        alternate?.let { return it }
        val addresses = BootstrapAddresses.resolve(
            listOf({ physical().filter { allowIpv6 || it is java.net.Inet4Address } }),
            listOf(system)
        )
        val first = BootstrapAddresses.dotCandidate(addresses, allowIpv6, null) ?: return null
        alternate = BootstrapAddresses.dotCandidate(addresses, allowIpv6, first)
        return first
    }
}
