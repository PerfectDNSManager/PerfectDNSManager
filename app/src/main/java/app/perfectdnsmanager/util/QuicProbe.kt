package app.perfectdnsmanager.util

import app.perfectdnsmanager.service.DnsVpnService
import java.net.Inet6Address
import java.net.InetAddress

/** One instance per benchmark pair. A failed sample's retry uses the other
 * routed address, without inserting a third measurement in the ranking. */
internal class QuicProbe(private val allowIpv6: Boolean = true) {
    private var tried: InetAddress? = null

    fun addresses(host: String): List<InetAddress> {
        val resolved = DnsVpnService.instance?.resolveForEncryptedDns(host) ?: InetAddress.getAllByName(host).toList()
        val candidates = resolved.filter {
            it !is Inet6Address || (allowIpv6 && DnsTester.hasRoute(it.hostAddress ?: return@filter false))
        }
        return BootstrapAddresses.quicCandidates(candidates, !allowIpv6, tried)
    }

    fun select(host: String): InetAddress? = addresses(host).firstOrNull()?.also { tried = it }
}
