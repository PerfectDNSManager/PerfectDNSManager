package app.perfectdnsmanager

import app.perfectdnsmanager.data.BenchmarkProfiles
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.util.ClassicDns
import org.junit.Assert.*
import org.junit.Test
import java.net.Inet6Address

class ClassicDnsTest {
    private val profile = DnsProfile(providerName="Test", name="Custom", type=DnsType.DEFAULT,
        primary="192.0.2.1", secondary="192.0.2.2", primaryV6="2001:db8::1", secondaryV6="2001:db8::2", isCustom=true)

    @Test fun noRetryOnDnsResponseAndNoIpv6WhenDisabled() {
        val reply = byteArrayOf(1,2,3)
        for (v6 in listOf(profile.primaryV6, null)) {
            var count = 0
            assertSame(reply, ClassicDns(profile.primary, v6).exchange { address, _ ->
                assertEquals(v6 != null, address is Inet6Address)
                count++
                reply
            })
            assertEquals(1, count)
        }
    }

    @Test fun retriesWithinSameSlotAndRecoversAfterNetworkChange() {
        val slot = ClassicDns(profile.secondary!!, profile.secondaryV6)
        val seen = mutableListOf<Int>()
        var budget = 0
        assertNull(slot.exchange { address, timeout ->
            budget += timeout
            seen += address.address.size
            if (address !is Inet6Address) assertEquals(profile.secondary, address.hostAddress)
            null
        })
        assertEquals(listOf(16, 4), seen)
        assertEquals(5000, budget)
        seen.clear()
        assertNotNull(slot.exchange { address, _ ->
            seen += address.address.size
            if (address is Inet6Address) byteArrayOf(1) else null
        })
        assertEquals(listOf(4, 16), seen)
        slot.exchange { address, _ -> assertTrue(address is Inet6Address); byteArrayOf(1) }
    }

    @Test fun reportsDistinctRoutedAddressesAndRespectsBlocking() {
        fun targets(allow: Boolean) = BenchmarkProfiles.targets(listOf(profile), allow) { true }
        assertEquals(listOf(profile.primary, profile.secondary, profile.primaryV6, profile.secondaryV6),
            targets(true).map { it.address })
        assertEquals(4, targets(true).map { it.label }.distinct().size)
        assertEquals(listOf(profile.primary, profile.secondary), targets(false).map { it.address })
        assertEquals(listOf(profile.primaryV6, profile.secondaryV6),
            BenchmarkProfiles.targets(listOf(profile), true) { ':' in it }.map { it.address })
        assertEquals(2, BenchmarkProfiles.targets(listOf(profile.copy(secondary=profile.primary,
            secondaryV6=profile.primaryV6)), true) { true }.size)
    }
}
