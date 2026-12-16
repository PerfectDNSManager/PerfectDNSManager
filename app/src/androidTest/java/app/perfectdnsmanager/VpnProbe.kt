package app.perfectdnsmanager

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetSocketAddress

/** Match the DNS address as well as the transport during VPN handover. */
internal fun Context.pdmVpnNetwork(): Network? {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return cm.allNetworks.firstOrNull { network ->
        cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
            cm.getLinkProperties(network)?.dnsServers?.any { it.hostAddress == "192.0.2.2" } == true
    }
}

/**
 * A published VPN can accept bindSocket() before Android routes traffic to it.
 * Connecting a UDP socket selects its source address without sending a packet.
 * Wait for the TUN address so no real DNS lookup is retried or warmed up.
 */
internal fun Network.awaitPdmDnsRoute() {
    val target = InetSocketAddress("192.0.2.2", 53)
    val deadline = SystemClock.elapsedRealtime() + 10_000
    var lastState: String
    do {
        try {
            DatagramSocket().use { probe ->
                // API 21 has to use the default route, just like the actual test query.
                if (Build.VERSION.SDK_INT >= 22) bindSocket(probe)
                probe.connect(target)
                if (probe.localAddress.hostAddress == "192.0.2.1") return
                lastState = "source address outside PDM"
            }
        } catch (failure: IOException) {
            lastState = failure.javaClass.simpleName
        }
        SystemClock.sleep(50)
    } while (SystemClock.elapsedRealtime() < deadline)
    throw AssertionError("PDM DNS route unavailable on VPN $this ($lastState)")
}
