package app.perfectdnsmanager

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import java.net.DatagramSocket
import java.net.SocketException

/** Match the DNS address as well as the transport during VPN handover. */
internal fun Context.pdmVpnNetwork(): Network? {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return cm.allNetworks.firstOrNull { network ->
        cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
            cm.getLinkProperties(network)?.dnsServers?.any { it.hostAddress == "192.0.2.2" } == true
    }
}

/**
 * Android can publish a VPN before it has installed this app's routes.
 * Only retry a local socket bind, never a DNS request or an assertion.
 */
internal fun Network.awaitUdpBinding() {
    if (Build.VERSION.SDK_INT < 22) {
        // Network.bindSocket(DatagramSocket) isn't available on Android 5.0.
        SystemClock.sleep(500)
        return
    }
    val deadline = SystemClock.elapsedRealtime() + 10_000
    while (true) {
        DatagramSocket().use { probe ->
            try {
                bindSocket(probe)
                return
            } catch (failure: SocketException) {
                if (SystemClock.elapsedRealtime() >= deadline) {
                    throw AssertionError("Could not bind a UDP probe to VPN $this", failure)
                }
            }
        }
        SystemClock.sleep(100)
    }
}
