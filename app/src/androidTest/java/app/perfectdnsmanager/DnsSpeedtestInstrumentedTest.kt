package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.data.BenchmarkProfiles
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.util.DnsTester
import app.perfectdnsmanager.util.DnsWire
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.Http
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DnsSpeedtestInstrumentedTest {
    @Test fun publicResolversUseTheActualSpeedtestPath() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSpeedtest") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val mode = InstrumentationRegistry.getArguments().getString("speedtestVpn") ?: "off"
        val endpoint = when (mode) {
            "cloudflare" -> "https://cloudflare-dns.com/dns-query"
            "gcore" -> "https://gcoredns.com/dns-query"
            "gcore-udp" -> "95.85.95.85"
            "cloudflare-h3" -> "h3://cloudflare-dns.com/dns-query"
            "uncensored" -> "https://anycast.uncensoreddns.org/dns-query"
            else -> null
        }
        fun stop() {
            ctx.startService(android.content.Intent(ctx, app.perfectdnsmanager.service.DnsVpnService::class.java)
                .setAction(app.perfectdnsmanager.service.DnsVpnService.ACTION_STOP))
            val deadline = android.os.SystemClock.elapsedRealtime() + 10000
            while (app.perfectdnsmanager.service.DnsVpnService.isVpnRunning && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(100)
        }
        stop()
        val results = JSONArray()
        try {
            if (endpoint != null) {
                org.junit.Assert.assertNull(android.net.VpnService.prepare(ctx))
                androidx.core.content.ContextCompat.startForegroundService(ctx, android.content.Intent(ctx, app.perfectdnsmanager.service.DnsVpnService::class.java)
                    .setAction(app.perfectdnsmanager.service.DnsVpnService.ACTION_START)
                    .putExtra(app.perfectdnsmanager.service.DnsVpnService.EXTRA_DNS_PRIMARY, endpoint))
                val deadline = android.os.SystemClock.elapsedRealtime() + 15000
                while (!app.perfectdnsmanager.service.DnsVpnService.isVpnRunning && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(100)
                org.junit.Assert.assertTrue(app.perfectdnsmanager.service.DnsVpnService.isVpnRunning)
                // The service starts before ConnectivityService publishes the VPN and its routes.
                val server = java.net.InetAddress.getByName("192.0.2.2")
                val readyDeadline = android.os.SystemClock.elapsedRealtime() + 15000
                var candidate = ctx.pdmVpnNetwork()
                while (candidate == null && android.os.SystemClock.elapsedRealtime() < readyDeadline) {
                    Thread.sleep(100)
                    candidate = ctx.pdmVpnNetwork()
                }
                val network = checkNotNull(candidate) { "VPN network with PDM DNS did not become ready" }
                network.awaitPdmDnsRoute()
                for (type in listOf(1, 28)) {
                    val query = DnsWire.buildQuery("example.com", 31000 + type).also { it[it.size - 3] = type.toByte() }
                    val answer = DnsWire.exchange(server, query, 15000) { socket ->
                        if (android.os.Build.VERSION.SDK_INT >= 22) network.bindSocket(socket)
                        true
                    }
                    val row = JSONObject().put("mode", mode).put("vpnQueryType", type)
                    if (answer != null) row.put("matches", DnsMessages.matches(query, answer)).put("rcode", answer[3].toInt() and 15)
                        .put("answerCount", org.xbill.DNS.Message(answer).getSection(org.xbill.DNS.Section.ANSWER).count { it.type == type })
                    else row.put("noResponse", true)
                    results.put(row)
                }
            }
            val client = Http.withTimeouts(5, 5, 5)
            for (host in listOf("gcoredns.com", "cloudflare-dns.com", "freedns.controld.com", "anycast.uncensoreddns.org")) {
                val url = "https://$host/" + if (host == "freedns.controld.com") "p0" else "dns-query"
                val row = JSONObject().put("host", host).put("mode", mode)
                row.put("warmup", DnsTester.measureDohLatency(url, client = client) ?: JSONObject.NULL)
                row.put("measured", DnsTester.measureDohLatency(url, client = client) ?: JSONObject.NULL)
                try {
                    row.put("addresses", java.net.InetAddress.getAllByName(host).map { it.hostAddress }.joinToString(","))
                    val query = DnsWire.buildQuery("google.com", 41235)
                    val request = Request.Builder().url(url).header("Accept", "application/dns-message")
                        .post(query.toRequestBody("application/dns-message".toMediaType())).build()
                    client.newCall(request).execute().use { response ->
                        val body = response.body.bytes()
                        val chain = response.handshake?.peerCertificates?.filterIsInstance<java.security.cert.X509Certificate>()?.toTypedArray()
                        if (chain != null) {
                            val rejected = try { app.perfectdnsmanager.util.TlsTrust.forHost("wrong-name.invalid").checkServerTrusted(chain, "UNKNOWN"); false }
                                catch (_: java.security.cert.CertificateException) { true }
                            org.junit.Assert.assertTrue("Wrong hostname must be rejected", rejected)
                            row.put("wrongHostnameRejected", rejected)
                        }
                        row.put("httpStatus", response.code).put("protocol", response.protocol.toString())
                            .put("contentType", response.header("Content-Type"))
                            .put("bytes", body.size).put("matches", DnsMessages.matches(query, body))
                    }
                } catch (e: Exception) { row.put("diagnosticError", e.toString()) }
                if (host == "gcoredns.com" || host == "anycast.uncensoreddns.org") {
                    row.put("dotWarmup", DnsTester.measureDotLatency(host) ?: JSONObject.NULL)
                    row.put("dotMeasured", DnsTester.measureDotLatency(host) ?: JSONObject.NULL)
                }
                if (host == "gcoredns.com") {
                    // Exercise the same retry and connection reuse as the speedtest UI.
                    val dot = DnsProfile.getDefaultPresets().single { it.type == DnsType.DOT && it.primary == host }
                    val samples = DnsTester.benchmark(BenchmarkProfiles.Target(dot, host, dot.name)) { false }
                    row.put("dotFirst", samples.first ?: JSONObject.NULL)
                    row.put("dotNext", samples.next ?: JSONObject.NULL)
                    row.put("udpPrimary", DnsTester.measureLatency("95.85.95.85") ?: JSONObject.NULL)
                    row.put("udpSecondary", DnsTester.measureLatency("2.56.220.2") ?: JSONObject.NULL)
                }
                if (host == "anycast.uncensoreddns.org") row.put("doq", DnsTester.measureDoqLatency("quic://$host") ?: JSONObject.NULL)
                if (host == "cloudflare-dns.com" || host == "anycast.uncensoreddns.org") row.put("doh3", DnsTester.measureDoh3Latency("h3://$host/dns-query") ?: JSONObject.NULL)
                if (host == "freedns.controld.com") row.put("controlDoq", DnsTester.measureDoqLatency("quic://p0.freedns.controld.com") ?: JSONObject.NULL)
                results.put(row)
                File(ctx.filesDir, "dns-speedtest.json").writeText(results.toString(2))
            }
            if (endpoint != null) for (index in 0..1) {
                val row = results.getJSONObject(index)
                org.junit.Assert.assertTrue("VPN query failed: $row", row.optBoolean("matches") &&
                    row.optInt("rcode", -1) == 0 && row.optInt("answerCount") > 0)
            }
        } finally { stop() }
    }
}
