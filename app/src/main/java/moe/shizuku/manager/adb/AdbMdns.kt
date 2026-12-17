// Vendored from RikkaApps/Shizuku v13.6.0 (Apache 2.0).
// Source: https://github.com/RikkaApps/Shizuku/tree/master/manager/src/main/java/moe/shizuku/manager/adb
// See NOTICE in repo root for full attribution.

package moe.shizuku.manager.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.Observer
import java.io.IOException
import kotlinx.coroutines.asExecutor
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket

@RequiresApi(Build.VERSION_CODES.R)
class AdbMdns(
    context: Context, private val serviceType: String,
    private val observer: Observer<Int>
) {

    @Volatile private var registered = false
    @Volatile private var running = false
    private var serviceName: String? = null
    private val listener = DiscoveryListener(this)
    private val nsdManager: NsdManager = context.getSystemService(NsdManager::class.java)

    // Keep references to API 34 callback types out of the legacy class.
    private val pending = mutableMapOf<String, () -> Unit>()

    fun start() {
        if (running) return
        running = true
        if (!registered) {
            nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        val cancel = synchronized(pending) { pending.values.toList().also { pending.clear() } }
        cancel.forEach { it() }
        if (registered) {
            nsdManager.stopServiceDiscovery(listener)
        }
    }

    private fun onDiscoveryStart() {
        registered = true
        if (!running) runCatching { nsdManager.stopServiceDiscovery(listener) }
    }

    private fun onDiscoveryStop() {
        registered = false
    }

    private fun onServiceFound(info: NsdServiceInfo) {
        if (!running) return
        if (Build.VERSION.SDK_INT >= 34) watchService(info)
        else {
            // Android 11–13 have only the one-shot resolution API.
            @Suppress("DEPRECATION")
            nsdManager.resolveService(info, ResolveListener(this))
        }
    }

    @RequiresApi(34)
    private fun watchService(info: NsdServiceInfo) {
        val name = info.serviceName
        synchronized(pending) {
            if (!running || name in pending) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    if (running) onServiceResolved(serviceInfo, serviceInfo.hostAddresses)
                }
                override fun onServiceLost() { this@AdbMdns.onServiceLost(info) }
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    synchronized(pending) { pending.remove(name) }
                }
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            pending[name] = { runCatching { nsdManager.unregisterServiceInfoCallback(callback) }; Unit }
            try {
                nsdManager.registerServiceInfoCallback(info, kotlinx.coroutines.Dispatchers.IO.asExecutor(), callback)
            } catch (_: RuntimeException) {
                pending.remove(name)
            }
        }
    }

    private fun onServiceLost(info: NsdServiceInfo) {
        synchronized(pending) { pending.remove(info.serviceName) }?.invoke()
        if (running && info.serviceName == serviceName) observer.onChanged(-1)
    }

    private fun onServiceResolved(resolvedService: NsdServiceInfo, addresses: List<java.net.InetAddress>) {
        if (!running || addresses.isEmpty() || resolvedService.port !in 1..65535) return
        val local = runCatching {
            NetworkInterface.getNetworkInterfaces()?.asSequence()?.any { iface ->
                iface.inetAddresses.asSequence().any { it in addresses }
            } == true
        }.getOrDefault(false)
        if (local && isPortAvailable(resolvedService.port) && running) {
            serviceName = resolvedService.serviceName
            observer.onChanged(resolvedService.port)
        }
    }

    private fun isPortAvailable(port: Int) = try {
        ServerSocket().use {
            it.bind(InetSocketAddress("127.0.0.1", port), 1)
            false
        }
    } catch (e: IOException) {
        true
    }

    internal class DiscoveryListener(private val adbMdns: AdbMdns) : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.v(TAG, "onDiscoveryStarted: $serviceType")

            adbMdns.onDiscoveryStart()
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStartDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.v(TAG, "onDiscoveryStopped: $serviceType")

            adbMdns.onDiscoveryStop()
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStopDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceFound: ${serviceInfo.serviceName}")

            adbMdns.onServiceFound(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceLost: ${serviceInfo.serviceName}")

            adbMdns.onServiceLost(serviceInfo)
        }
    }

    internal class ResolveListener(private val adbMdns: AdbMdns) : NsdManager.ResolveListener {
        override fun onResolveFailed(nsdServiceInfo: NsdServiceInfo, i: Int) {}

        override fun onServiceResolved(nsdServiceInfo: NsdServiceInfo) {
            // Only registered on API 30–33.
            @Suppress("DEPRECATION")
            adbMdns.onServiceResolved(nsdServiceInfo, listOfNotNull(nsdServiceInfo.host))
        }

    }

    companion object {
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        const val TAG = "AdbMdns"
    }
}
