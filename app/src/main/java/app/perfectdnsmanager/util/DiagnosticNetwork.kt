package app.perfectdnsmanager.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import app.perfectdnsmanager.BuildConfig
import app.perfectdnsmanager.R
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.service.DnsVpnService
import okhttp3.Request
import org.json.JSONObject

/** UI and report must describe the same route as the probe, including VPN restarts. */
internal data class DiagnosticNetwork(
    val network: Network?,
    val connection: String,
    val localIp: String,
    val profile: DnsProfile?,
    val privateDns: String?,
    val tunnel: Any?,
    val blockV6: Boolean
) {
    companion object {
        @Suppress("DEPRECATION")
        fun capture(context: Context, profile: DnsProfile?, blockV6: Boolean): DiagnosticNetwork {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = if (Build.VERSION.SDK_INT >= 23) runCatching { cm.activeNetwork }.getOrNull() else null
            val kind = runCatching {
                if (Build.VERSION.SDK_INT >= 23) {
                    val caps = cm.getNetworkCapabilities(active)
                    when {
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WiFi"
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "4G/5G"
                        else -> null
                    }
                } else when (cm.activeNetworkInfo?.type) {
                    ConnectivityManager.TYPE_ETHERNET -> "Ethernet"
                    ConnectivityManager.TYPE_WIFI -> "WiFi"
                    ConnectivityManager.TYPE_MOBILE -> "4G/5G"
                    else -> null
                }
            }.getOrNull() ?: context.getString(R.string.report_conn_unknown)
            val dot = if (PrivateDnsGuard.isStrictActive(context)) PrivateDnsGuard.specifier(context) else null
            return DiagnosticNetwork(active, kind, LocalNetworkInfo.ipv4Address(), profile, dot,
                DnsVpnService.instance?.tunnelToken, blockV6)
        }
    }
}

internal data class WanProbe(val ip: String, val isp: String?) {
    companion object {
        fun lookup(ipv4: Boolean): WanProbe? = try {
            val request = Request.Builder().url("${BuildConfig.PDM_BASE_URL}/api/whoami").build()
            WhoamiClients.forFamily(ipv4).newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val json = JSONObject(Http.readText(response.body, 16 * 1024))
                val ip = json.optString("ip")
                if (if (ipv4) ProfileValidation.isIpv4(ip) else ProfileValidation.isIpv6(ip))
                    WanProbe(ip, json.optString("isp").takeIf { it.isNotBlank() })
                else null
            }
        } catch (_: Exception) { null }
    }
}
