package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.perfectdnsmanager.service.UnboundBackend
import app.perfectdnsmanager.service.UnboundNative
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.xbill.DNS.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class UnboundInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun query(name: String, type: Int) = Message.newQuery(org.xbill.DNS.Record.newRecord(Name.fromString(name), type, DClass.IN)).toWire()

    @Test fun authenticatedDotResolvesBothFamiliesAndValidatesDnssec() {
        UnboundBackend.open(context, "unbound://one.one.one.one").use { backend ->
            for (type in listOf(Type.A, Type.AAAA)) {
                val request = query("cloudflare.com.", type)
                val wire = backend.query(request)
                assertNotNull("No authenticated DoT answer for type $type", wire)
                val answer = Message(wire!!)
                assertEquals(Message(request).header.id, answer.header.id)
                assertEquals(Rcode.NOERROR, answer.rcode)
                assertTrue(answer.getSection(Section.ANSWER).any { it.type == type })
                assertTrue("Signed cloudflare.com must validate", answer.header.getFlag(Flags.AD.toInt()))
                assertNotNull(backend.query(request)) // Cached response remains usable.
            }
            val bogus = backend.query(query("dnssec-failed.org.", Type.A))
            assertTrue("Bogus DNSSEC must fail closed", bogus == null || Message(bogus).rcode == Rcode.SERVFAIL)
        }
    }

    @Test fun standaloneRecursionValidatesDnssecAndDoesNotNeedProviderBootstrap() {
        checkRecursion(blockIpv6 = true)
    }

    @Test fun standaloneRecursionWithDefaultIpv6PolicyReturnsBothFamilies() {
        checkRecursion(blockIpv6 = false)
    }

    private fun checkRecursion(blockIpv6: Boolean) {
        // An unavailable or explicitly disabled transport must not strip AAAA records.
        val prefs = context.getSharedPreferences("prefs", 0)
        val previous = prefs.all["disable_ipv6"] as? Boolean
        if (blockIpv6) prefs.edit().putBoolean("disable_ipv6", true).commit()
        else prefs.edit().remove("disable_ipv6").commit()
        try {
            val opening = android.os.SystemClock.elapsedRealtime()
            UnboundBackend.open(context, "unbound://recursive").use { backend ->
                android.util.Log.i("PdmRecursive", "blockV6=$blockIpv6 openMs=${android.os.SystemClock.elapsedRealtime() - opening}")
                for (type in listOf(Type.A, Type.A, Type.A, Type.AAAA)) {
                    val request = query("cloudflare.com.", type)
                    val start = android.os.SystemClock.elapsedRealtime()
                    val answer = Message(requireNotNull(backend.query(request)))
                    android.util.Log.i("PdmRecursive", "blockV6=$blockIpv6 type=$type ms=${android.os.SystemClock.elapsedRealtime()-start}")
                    assertEquals(Rcode.NOERROR, answer.rcode)
                    assertTrue(answer.getSection(Section.ANSWER).any { it.type == type })
                    assertTrue(answer.header.getFlag(Flags.AD.toInt()))
                }
                val bogus = backend.query(query("dnssec-failed.org.", Type.A))
                assertTrue(bogus == null || Message(bogus).rcode == Rcode.SERVFAIL)
            }
            assertEquals(blockIpv6, prefs.getBoolean("disable_ipv6", false))
            assertEquals(blockIpv6, prefs.contains("disable_ipv6"))
        } finally {
            if (previous == null) prefs.edit().remove("disable_ipv6").commit()
            else prefs.edit().putBoolean("disable_ipv6", previous).commit()
        }
    }

    @Test fun closingDuringNativeRootPrimingIsSafe() {
        val anchors = File(context.cacheDir, "prime-root.key").apply {
            context.assets.open("unbound/root.key").use { input -> outputStream().use { input.copyTo(it) } }
        }
        val pool = Executors.newSingleThreadExecutor()
        try {
            pool.submit {
                for (delay in listOf(0L, 10L, 50L)) {
                    val handle = UnboundNative.create(emptyArray(), "", anchors.absolutePath, true, false)
                    assertTrue(handle != 0L)
                    try {
                        if (delay != 0L) Thread.sleep(delay)
                    } finally {
                        UnboundNative.destroy(handle)
                    }
                    assertNull(UnboundNative.resolve(handle, ".", Type.NS))
                }
            }.get(10, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
            anchors.delete()
        }
    }

    @Test fun controlledRootReferralReachesSeparateAuthoritativeServer() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("recursiveFixture") == "true")
        // Unsigned, isolated hierarchy: DNSSEC is tested separately with the production anchors.
        // Production UnboundBackend always uses the bundled IANA anchors, never this file.
        val anchors = File(context.cacheDir, "unsigned-recursion-fixture.key").apply { writeText("") }
        val handle = UnboundNative.create(emptyArray(), "", anchors.absolutePath, true, false)
        assertTrue(handle != 0L)
        try {
            for (type in listOf(Type.A, Type.AAAA)) {
                val response = Message(requireNotNull(UnboundNative.resolve(handle, "www.pdmproof.", type)))
                assertEquals(Rcode.NOERROR, response.rcode)
                assertFalse(response.header.getFlag(Flags.AD.toInt()))
                val address = response.getSection(Section.ANSWER).first { it.type == type }
                if (type == Type.A) assertEquals("203.0.113.80", (address as ARecord).address.hostAddress)
                else assertEquals(java.net.InetAddress.getByName("2001:db8::80"), (address as AAAARecord).address)
            }
        } finally { UnboundNative.destroy(handle); anchors.delete() }
    }

    @Test fun nativeModesNeverFallBackToRecursionImplicitly() {
        assertEquals(0L, UnboundNative.create(emptyArray(), "", "", false, true))
        assertEquals(0L, UnboundNative.create(arrayOf("1.1.1.1@853#one.one.one.one"), "", "", true, true))
    }

    @Test fun wrongTlsNameFailsClosedAndClosingPendingQueriesIsSafe() {
        fun asset(name: String): String = File(context.cacheDir, "test-$name").apply {
            context.assets.open("unbound/$name").use { input -> outputStream().use { input.copyTo(it) } }
        }.absolutePath
        val handle = UnboundNative.create(arrayOf("1.1.1.1@853#wrong.invalid"), asset("cacert.pem"), asset("root.key"), false, true)
        assertTrue(handle != 0L)
        try {
            val wire = UnboundNative.resolve(handle, "cloudflare.com.", Type.A)
            if (wire != null) {
                val failure = Message(wire)
                assertEquals("Wrong TLS name must return only SERVFAIL: $failure", Rcode.SERVFAIL, failure.rcode)
                assertTrue(failure.getSection(Section.ANSWER).isEmpty())
            }
        }
        finally { UnboundNative.destroy(handle); UnboundNative.destroy(handle) }
        val backend = UnboundBackend.open(context, "unbound://one.one.one.one")
        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures = (1..4).map { pool.submit<ByteArray?> { backend.query(query("$it.example.com.", Type.A)) } }
            backend.close(); backend.close()
            futures.forEach { it.get(12, TimeUnit.SECONDS) }
            assertNull(backend.query(query("cloudflare.com.", Type.A)))
        } finally { backend.close(); pool.shutdownNow() }
    }
}
