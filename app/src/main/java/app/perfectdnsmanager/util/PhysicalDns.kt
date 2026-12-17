package app.perfectdnsmanager.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArraySet

/** One process-wide callback for both provider bootstrap and ISP diagnostics. */
internal object PhysicalNetworks {
    private val known = CopyOnWriteArraySet<Network>()
    private val observer = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { known.add(network) }
        override fun onLost(network: Network) { known.remove(network) }
    }

    fun initialize(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        // The default request already excludes VPNs. Never hold an Activity.
        runCatching { cm.registerNetworkCallback(NetworkRequest.Builder().build(), observer) }
    }

    fun candidates(cm: ConnectivityManager): List<Network> {
        val tracked = known.toList()
        if (tracked.isNotEmpty()) return tracked
        // Legacy Android or a cold service before the first callback. The active
        // network alone is insufficient when the PDM VPN is already established.
        @Suppress("DEPRECATION")
        return cm.allNetworks.toList()
    }
}

/** Skip VPN and disappearing links, including physical links that have no DNS yet. */
internal fun Context.physicalDnsServer(): InetAddress? {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return PhysicalNetworks.candidates(cm).firstNotNullOfOrNull { network ->
        val caps = cm.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return@firstNotNullOfOrNull null
        cm.getLinkProperties(network)?.dnsServers?.firstOrNull()
    }
}
