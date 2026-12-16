package app.perfectdnsmanager

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.service.DnsVpnService
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DnsWire
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.xbill.DNS.Message
import org.xbill.DNS.Section

@RunWith(AndroidJUnit4::class)
class DoqConcurrencyInstrumentedTest {
    @Test fun concurrentAAndAaaaWaitForColdConnection() {
        val endpoint = InstrumentationRegistry.getArguments().getString("doqEndpoint") ?: "quic://p0.freedns.controld.com"
        runVpnChecks(List(3) { endpoint }, sequential = false)
    }

    /** Opt in with -e doqProfiles 1802,1903,1913,1923,1933,1230 on a disposable AVD. */
    @Test fun sequentialAndConcurrentLookupsOnTheSameVpn() {
        val ids = InstrumentationRegistry.getArguments().getString("doqProfiles")
        assumeTrue(!ids.isNullOrBlank())
        val presets = DnsProfile.getDefaultPresets().filter { it.type == DnsType.DOQ }.associateBy { it.id.toString() }
        val endpoints = ids!!.split(',').map { presets.getValue(it).primary }
        runVpnChecks(endpoints, sequential = true)
    }

    private fun runVpnChecks(endpoints: List<String>, sequential: Boolean) {
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        if (Build.VERSION.SDK_INT >= 23) {
            val command = "appops set ${ctx.packageName} ACTIVATE_VPN allow"
            ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        assertNull(android.net.VpnService.prepare(ctx))
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putBoolean("disable_ipv6", false).commit()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun active() = cm.allNetworks.firstOrNull {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        val pool = Executors.newFixedThreadPool(8)
        val failures = mutableListOf<String>()
        try {
            for ((round, endpoint) in endpoints.withIndex()) {
                androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, DnsVpnService::class.java)
                    .setAction(DnsVpnService.ACTION_START).putExtra(DnsVpnService.EXTRA_DNS_PRIMARY, endpoint))
                val end = SystemClock.elapsedRealtime() + 15000
                while ((!DnsVpnService.isVpnRunning || active() == null) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
                assertTrue(DnsVpnService.isVpnRunning)
                val vpn = checkNotNull(active())
                vpn.awaitUdpBinding()
                if (sequential) {
                    for (i in 0..5) lookup(vpn, round, i)?.let { failures.add(it) }
                }
                val latch = CountDownLatch(1)
                val jobs = (6..13).map { index -> pool.submit(Callable {
                    latch.await()
                    lookup(vpn, round, index)
                }) }
                latch.countDown()
                jobs.forEach { it.get(25, TimeUnit.SECONDS)?.let { failure -> failures.add(failure) } }
                ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
                val stopEnd = SystemClock.elapsedRealtime() + 10000
                while ((DnsVpnService.isVpnRunning || active() != null) && SystemClock.elapsedRealtime() < stopEnd) SystemClock.sleep(50)
                assertFalse(DnsVpnService.isVpnRunning || active() != null)
            }
        } finally {
            pool.shutdownNow()
            ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
        }
        assertTrue("DoQ failures: $failures", failures.isEmpty())
    }

    private fun lookup(vpn: Network, round: Int, index: Int): String? {
        val type = if (index % 2 == 0) 1 else 28
        val q = DnsWire.buildQuery("example.com", 1200 + round * 16 + index).also { it[it.size - 3] = type.toByte() }
        val start = SystemClock.elapsedRealtime()
        val r = DnsWire.exchange(InetAddress.getByName("192.0.2.2"), q, 18000) { socket ->
            if (Build.VERSION.SDK_INT >= 22) try { vpn.bindSocket(socket) }
            catch (error: Exception) { throw AssertionError("Cannot bind DNS probe to VPN $vpn", error) }
            true
        }
        val outcome = when {
            r == null -> "timeout"
            !DnsMessages.matches(q, r) -> "mismatch"
            else -> Message(r).let { msg ->
                when {
                    msg.rcode != 0 -> "rcode=${msg.rcode}"
                    msg.getSection(Section.ANSWER).none { it.type == type } -> "missing"
                    else -> "ok"
                }
            }
        }
        val result = "round=$round index=$index type=$type ms=${SystemClock.elapsedRealtime() - start} $outcome"
        android.util.Log.i("PdmDoqCheck", result)
        return if (outcome == "ok") null else result
    }
}
