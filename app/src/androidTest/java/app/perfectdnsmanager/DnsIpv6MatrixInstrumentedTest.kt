package app.perfectdnsmanager

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.data.UnboundMode
import app.perfectdnsmanager.service.DnsVpnService
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DnsWire
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Rcode
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.io.File
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** Live catalogue diagnostic, opt-in; network failures are recorded separately from VPN routing. */
@RunWith(AndroidJUnit4::class)
class DnsIpv6MatrixInstrumentedTest {
    @Test fun catalogueIpv6Matrix() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("ipv6Matrix") == "true")
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val prefs = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun shell(command: String) {
            ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        shell("appops set ${ctx.packageName} ACTIVATE_VPN allow")
        shell("settings put global private_dns_mode off")
        assertNull(android.net.VpnService.prepare(ctx))
        fun waitVpn(on: Boolean) {
            val end = SystemClock.elapsedRealtime() + 15000
            while (SystemClock.elapsedRealtime() < end) {
                val active = cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
                if (active == on && DnsVpnService.isVpnRunning == on) return
                SystemClock.sleep(50)
            }
            error("VPN transition timeout: $on")
        }
        fun stop() { ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP)); waitVpn(false) }
        fun probe(): Boolean = try {
            Socket().use { s -> s.soTimeout = 2000; s.connect(InetSocketAddress("fec0::2", 18089), 2000)
                s.getInputStream().bufferedReader().readLine() == "PDM_IPV6_OK" }
        } catch (_: Exception) { false }
        fun systemV6(): String = try { InetAddress.getAllByName("ipv6.google.com").filterIsInstance<Inet6Address>().joinToString { it.hostAddress ?: "" } }
            catch (e: Exception) { "ERROR:${e.javaClass.simpleName}" }
        val out = File(ctx.filesDir, "ipv6-matrix.jsonl")
        out.writeText("")
        stop()
        assertTrue("Host IPv6 probe required", probe())
        out.appendText(JSONObject().put("baselineIpv6", true).put("systemAAAA", systemV6()).toString()+"\n")
        prefs.edit().putBoolean("disable_ipv6", false).remove("excluded_apps_json").commit()
        val provider = InstrumentationRegistry.getArguments().getString("matrixProvider")
        val profiles = (DnsProfile.getDefaultPresets() + DnsProfile(providerName = "Regression", name = "Unreachable local DoH", type = DnsType.DOH, primary = "https://127.0.0.1:9/dns-query")).filter { it.type != DnsType.DOT && (provider == null || it.providerName == provider) }
        val routingFailures = mutableListOf<String>()
        val recursiveFailures = mutableListOf<String>()
        assertTrue("No VPN profile matched $provider", profiles.isNotEmpty())
        try {
            for (p in profiles) {
                val row = JSONObject().put("provider", p.providerName).put("name", p.name).put("type", p.type.name).put("endpoint", p.primary)
                try {
                    androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, DnsVpnService::class.java)
                        .setAction(DnsVpnService.ACTION_START).putExtra(DnsVpnService.EXTRA_DNS_PRIMARY, p.primary))
                    waitVpn(true)
                    val vpn = cm.allNetworks.first {
                        cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                    }
                    vpn.awaitUdpBinding()
                    val works = probe(); row.put("ipv6Socket", works)
                    if (!works) routingFailures.add(p.primary)
                    // DNS over IPv4 must still carry AAAA records. No system cache can answer this explicit query.
                    val recursive = UnboundMode.isRecursive(p.primary)
                    // The native recursive resolver waits up to 20 s before returning SERVFAIL.
                    val timeoutMs = if (recursive) 22000 else 14000
                    var hasAaaa = false
                    for (type in listOf(Type.A, Type.AAAA)) {
                        val q = DnsWire.buildQuery("example.com", 0x1200+type)
                        q[q.size-3] = type.toByte()
                        val started = SystemClock.elapsedRealtime()
                        val r = DnsWire.exchange(InetAddress.getByName("192.0.2.2"), q, timeoutMs) { socket ->
                            if (Build.VERSION.SDK_INT >= 22) try { vpn.bindSocket(socket) }
                            catch (error: Exception) { throw AssertionError("Cannot bind DNS probe to VPN $vpn", error) }
                            true
                        }
                        val label = Type.string(type)
                        row.put("${label}Ms", SystemClock.elapsedRealtime() - started)
                        val message = r?.let { Message(it) }
                        val matches = r != null && DnsMessages.matches(q, r)
                        val count = message?.getSection(Section.ANSWER)?.count { it.type == type } ?: 0
                        val ok = matches && message?.rcode == Rcode.NOERROR && count > 0
                        if (type == Type.AAAA) hasAaaa = ok
                        val status = if (message == null) "TIMEOUT" else "valid=$matches,rcode=${message.rcode},records=$count"
                        row.put(label, status)
                        if (recursive) {
                            val validated = message?.header?.getFlag(Flags.AD.toInt()) == true
                            row.put("${label}Validated", validated)
                            if (!ok || !validated) recursiveFailures.add("$label $status AD=$validated")
                        }
                    }
                    row.put("systemAAAA", if (hasAaaa) systemV6() else "SKIPPED: upstream failure")
                    if (p.providerName == "Regression") {
                        assertEquals("valid=true,rcode=2,records=0", row.getString("A"))
                        assertEquals("valid=true,rcode=2,records=0", row.getString("AAAA"))
                    }
                } catch (e: Exception) { row.put("error", e.javaClass.simpleName+":"+e.message); routingFailures.add(p.primary+":"+e.javaClass.simpleName) }
                finally { stop() }
                out.appendText(row.toString()+"\n")
                android.util.Log.i("PdmIpv6Matrix", row.toString())
            }
        } finally { stop(); prefs.edit().putBoolean("disable_ipv6", false).commit() }
        assertTrue("IPv6 routing failures: $routingFailures", routingFailures.isEmpty())
        assertTrue("Unbound recursion failed: $recursiveFailures", recursiveFailures.isEmpty())
    }
}
