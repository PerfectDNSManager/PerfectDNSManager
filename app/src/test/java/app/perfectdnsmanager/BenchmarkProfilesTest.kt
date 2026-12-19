package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import org.junit.Assert.*
import org.junit.Test

class BenchmarkProfilesTest {
    private val base = DnsProfile(id=7, providerName="Example", name="Standard", type=DnsType.DOH,
        primary="https://dns.example.com/dns-query")

    @Test fun classicSummaryRequiresIndependentProvidersAndWorkingIpv4() {
        val summary = BenchmarkProfiles.ClassicSummary()
        val first = base.copy(type = DnsType.DEFAULT, primary = "192.0.2.1",
            primaryV6 = "2001:db8::1", secondaryV6 = "2001:db8::2")
        val second = first.copy(providerName = "Other", primary = "192.0.2.2",
            primaryV6 = "2001:db8::3", secondaryV6 = null)
        fun runProfile(profile: DnsProfile, v4: Boolean, v6: Boolean) {
            BenchmarkProfiles.targets(listOf(profile), true) { true }.forEach {
                summary.record(it, if (':' in it.address) v6 else v4)
            }
        }
        runProfile(first, true, false)
        runProfile(second.copy(isCustom = true), true, false)
        runProfile(second.copy(isOperatorDns = true), true, false)
        runProfile(base.copy(providerName = "Other"), true, false)
        assertEquals(0, summary.sharedIpv6FailureCount())
        runProfile(second, false, false)
        assertEquals(0, summary.sharedIpv6FailureCount())
        runProfile(second, true, false)
        assertEquals(2, summary.sharedIpv6FailureCount())
        runProfile(first, true, true)
        assertEquals(0, summary.sharedIpv6FailureCount())
    }

    @Test fun disabledOrUnroutedIpv6DoesNotCountAsFailed() {
        val profiles = listOf("One", "Two").map { name ->
            base.copy(providerName = name, type = DnsType.DEFAULT,
                primary = "192.0.2.1", primaryV6 = "2001:db8::1")
        }
        for (allowV6 in listOf(true, false)) {
            val summary = BenchmarkProfiles.ClassicSummary()
            val targets = BenchmarkProfiles.targets(profiles, allowV6) { !allowV6 || ':' !in it }
            assertEquals(2, targets.size)
            targets.forEach { summary.record(it, success = true) }
            assertEquals(0, summary.sharedIpv6FailureCount())
        }
    }
    @Test fun includesPersonalProfilesEvenWhenPresetsAreFilteredOrShareTheirEndpoint() {
        val alias = base.copy(id=8, name="My resolver", isCustom=true)
        val secondAlias = alias.copy(id=9, name="My second profile")
        val personalDot = base.copy(id=10, type=DnsType.DOT, primary="dns.example.com", isCustom=true,
            isAdblock=true, isOperatorDns=true)
        assertEquals(listOf(base, alias, secondAlias, personalDot), BenchmarkProfiles.select(
            listOf(base, alias, secondAlias, personalDot, base.copy(id=11)), false, false, false))
        assertTrue(BenchmarkProfiles.select(listOf(alias.copy(primary="http://insecure.example")),true,true,true).isEmpty())
    }
    @Test fun keepsDifferentProfilesAndPersonalImportsButDeduplicatesEndpoints() {
        val personal = base.copy(id=8, name="Personal", primary="https://dns.example.com/personal", isCustom=true)
        assertEquals(listOf(base, personal), BenchmarkProfiles.select(listOf(base, personal,
            base.copy(id=9, providerName="Alias")), false, false, false))
    }
    @Test fun respectsRestrictionsAndNeverStartsUnboundForBenchmark() {
        val profiles = listOf(base, base.copy(isAdblock=true, primary="https://dns.example.com/ads"),
            base.copy(isOperatorDns=true, primary="https://dns.example.com/isp"),
            base.copy(type=DnsType.UNBOUND, primary="unbound://dns.example.com"),
            base.copy(type=DnsType.DOT, primary="dns.example.com"))
        assertEquals(listOf(base), BenchmarkProfiles.select(profiles, false, false, false))
        assertEquals(4, BenchmarkProfiles.select(profiles, true, true, true).size)
    }
}
