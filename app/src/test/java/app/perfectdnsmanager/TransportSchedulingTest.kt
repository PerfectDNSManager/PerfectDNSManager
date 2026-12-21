package app.perfectdnsmanager

import app.perfectdnsmanager.service.DnsQueryExecutor
import app.perfectdnsmanager.service.QuicAttempts
import app.perfectdnsmanager.util.BootstrapAddresses
import app.perfectdnsmanager.util.DotProbe
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.*
import org.junit.Test

class TransportSchedulingTest {
    private val a = InetAddress.getByName("192.0.2.1")
    private val b = InetAddress.getByName("192.0.2.2")
    private val v6 = InetAddress.getByName("2001:db8::1")

    @Test fun retryChangesAddressWithoutOverridingFamilyPolicy() {
        val all = listOf(v6, a, a, b)
        assertEquals(listOf(a, v6), BootstrapAddresses.quicCandidates(all, false))
        assertEquals(listOf(a, b), BootstrapAddresses.quicCandidates(all, true))
        assertEquals(b, BootstrapAddresses.quicCandidates(all, true, a).first())
        assertEquals(a, BootstrapAddresses.quicCandidates(all, false, v6).first())
        assertTrue(BootstrapAddresses.quicCandidates(listOf(v6), true, v6).isEmpty())
    }

    @Test fun dotRetryUsesADifferentAddressWithoutEnablingBlockedIpv6() {
        val all = listOf(v6, a, a, b)
        assertEquals(a, BootstrapAddresses.dotCandidate(all, true, null))
        assertEquals(b, BootstrapAddresses.dotCandidate(all, true, a))
        assertEquals(b, BootstrapAddresses.dotCandidate(listOf(b, a), false, a))
        assertEquals(v6, BootstrapAddresses.dotCandidate(listOf(a, v6), true, a))
        assertEquals(a, BootstrapAddresses.dotCandidate(listOf(a, v6), false, a))
        assertEquals(v6, BootstrapAddresses.dotCandidate(listOf(v6), true, null))
        assertNull(BootstrapAddresses.dotCandidate(listOf(v6), false, null))
        assertNull(BootstrapAddresses.dotCandidate(emptyList(), true, a))
    }

    @Test fun dotDoesNotDependOnTheActiveVpnOrASecondLookupForTheRetry() {
        var physicalCalls = 0
        var systemCalls = 0
        val probe = DotProbe(true, physical = {
            physicalCalls++
            listOf(a, b)
        }, system = {
            systemCalls++
            throw java.net.UnknownHostException()
        })
        assertEquals(a, probe.select())
        assertEquals(b, probe.select())
        assertEquals(1, physicalCalls)
        assertEquals(0, systemCalls)
    }

    @Test fun dotCanResolveAgainWhenTheFirstLookupFailed() {
        var calls = 0
        val probe = DotProbe(true, physical = { emptyList() }, system = {
            if (++calls == 1) throw java.net.UnknownHostException()
            listOf(b)
        })
        assertNull(probe.select())
        assertEquals(b, probe.select())
    }

    @Test fun dotFallsBackToUsableSystemAddressesAndHonorsIpv6Preference() {
        val probe = DotProbe(false, physical = { listOf(v6) }, system = { listOf(a, v6) })
        assertEquals(a, probe.select())
        assertEquals(a, probe.select())
        assertNull(DotProbe(false, { emptyList() }, { listOf(v6) }).select())
        assertEquals(v6, DotProbe(true, { listOf(v6) }, { emptyList() }).select())
    }

    @Test fun anotherAddressGetsOnlyTheRemainingTimeAndNoThirdHandshake() {
        var time = 0L
        val budget = QuicAttempts(0) { time }
        val tried = mutableListOf<InetAddress>()
        assertEquals(b, budget.connect(listOf(a,b,v6)) { ip, ms ->
            tried.add(ip)
            if (ip == a) {
                assertEquals(5000L, ms)
                time = TimeUnit.MILLISECONDS.toNanos(15000)
                throw SocketTimeoutException()
            }
            assertEquals(1000L, ms)
            ip
        })
        assertEquals(listOf(a,b), tried)
        assertNull(budget.connect(listOf(v6)) { _, _ -> fail() })
        time = TimeUnit.SECONDS.toNanos(16)
        assertEquals(0L, budget.remainingMs(5000))
    }

    @Test fun certificateRejectionIsTerminal() {
        val budget = QuicAttempts(0) { 0 }
        var count = 0
        try {
            budget.connect<Unit>(listOf(a,b)) { _, _ ->
                count++
                throw java.io.IOException(CertificateException("invalid"))
            }
            fail()
        } catch (_: java.io.IOException) { assertEquals(1, count) }
    }

    @Test fun saturationRejectsNewWorkAndQueuedPacketsExpireBeforeDispatch() {
        val clock = AtomicLong()
        val executor = DnsQueryExecutor(1, clock::get)
        val active = CountDownLatch(2)
        val release = CountDownLatch(1)
        val unavailable = CountDownLatch(9)
        val unexpected = AtomicInteger()
        try {
            repeat(10) {
                executor.submit(unavailable::countDown) {
                    active.countDown()
                    release.await(10, TimeUnit.SECONDS)
                }
            }
            assertTrue(active.await(5, TimeUnit.SECONDS))
            executor.submit(unavailable::countDown) { unexpected.incrementAndGet() }
            assertEquals(8L, unavailable.count)
            clock.set(TimeUnit.SECONDS.toNanos(2))
            release.countDown()
            assertTrue(unavailable.await(5, TimeUnit.SECONDS))
            assertEquals(0, unexpected.get())
        } finally { release.countDown(); executor.shutdownNow() }
    }
}
