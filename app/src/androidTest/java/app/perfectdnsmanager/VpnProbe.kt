package app.perfectdnsmanager

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArraySet

/** One observer per instrumentation process. Never retain an activity or register on each poll. */
private object TestVpnNetworks : ConnectivityManager.NetworkCallback() {
    val available = CopyOnWriteArraySet<Network>()

    init {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .build()
        cm.registerNetworkCallback(request, this)
    }

    override fun onAvailable(network: Network) { available.add(network) }
    override fun onLost(network: Network) { available.remove(network) }
}

/** Match the DNS address as well as the transport during VPN handover. */
internal fun Context.pdmVpnNetwork(): Network? {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return TestVpnNetworks.available.firstOrNull { network ->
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

/** Android 5 can require an explicit acknowledgement before enabling the VPN. */
internal fun AccessibilityNodeInfo.acceptVpnConsent() {
    if (packageName?.toString() != "com.android.vpndialogs") return
    fun checkBoxes(node: AccessibilityNodeInfo) {
        if (node.isCheckable) {
            val accepted = if (Build.VERSION.SDK_INT >= 36) {
                node.getChecked() == AccessibilityNodeInfo.CHECKED_STATE_TRUE
            } else {
                @Suppress("DEPRECATION") // The three-state getter was added in API 36.
                node.isChecked
            }
            if (!accepted) node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let(::checkBoxes)
    }
    checkBoxes(this)
    findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull { it.isEnabled }
        ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
}
