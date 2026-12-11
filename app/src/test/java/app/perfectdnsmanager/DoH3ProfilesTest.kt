package app.perfectdnsmanager

import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.util.ProfileValidation
import org.junit.Assert.*
import org.junit.Test

class DoH3ProfilesTest {
    @Test fun strictSchemePreservesPersonalPathsAndRejectsUnsafeUrls() {
        for (url in listOf("h3://dns.example.com/dns-query", "h3://dns.example.com:8443/id%2Fdevice?token=a%2Bb"))
            assertTrue(url, ProfileValidation.isValidPrimary(DnsType.DOH3, url))
        for (url in listOf("https://dns.example.com/dns-query", "http://dns.example.com/", "quic://dns.example.com",
            "h3://user:password@dns.example.com/", "h3://dns.example.com/#fragment", "h3://dns.example.com:0/", "h3://dns.example.com:65536/"))
            assertFalse(url, ProfileValidation.isValidPrimary(DnsType.DOH3, url))
    }
    @Test fun onlyVerifiedProvidersReceiveHttp3AndKeepFilteringPolicy() {
        val all = DnsProfile.getDefaultPresets()
        val h3 = all.filter { it.type == DnsType.DOH3 }
        assertEquals(setOf("Cloudflare", "ControlD", "NextDNS", "AdGuard", "dns.sb", "Google", "Digitale Gesellschaft", "xdp.es"), h3.map { it.providerName }.toSet())
        assertEquals(26, h3.size)
        for (profile in h3.filter { it.id != 2210L }) {
            val source = all.single { it.id == profile.id - 200000L }
            assertEquals(source.isAdblock, profile.isAdblock)
            assertEquals(source.name, profile.name)
            assertEquals(source.primary.replaceFirst("https://", "h3://"), profile.primary)
        }
        assertFalse(app.perfectdnsmanager.data.ProfileCatalog.visible(h3, false, true).any { it.isAdblock })
    }
    @Test fun removingPersonalNextDnsHttp3AlsoRemovesItsSavedIdentifier() {
        for (endpoint in listOf("h3://dns.nextdns.io/abc123", "https://dns.nextdns.io/abc123", "abc123.dns.nextdns.io", "quic://abc123.dns.nextdns.io", "unbound://abc123.dns.nextdns.io"))
            assertEquals("abc123", app.perfectdnsmanager.data.NextDnsProfiles.resolverId(endpoint))
        for (endpoint in listOf("h3://dns.nextdns.io.evil.test/abc123", "h3://user@dns.nextdns.io/abc123", "h3://dns.nextdns.io/%61bc123", "45.90.28.0"))
            assertNull(app.perfectdnsmanager.data.NextDnsProfiles.resolverId(endpoint))
    }
    @Test fun defaultHttp3ProfilesHaveValidUniqueIdentities() {
        val profiles = DnsProfile.getDefaultPresets()
        assertEquals(profiles.size, profiles.map { it.id }.distinct().size)
        assertTrue(profiles.any { it.providerName == "Cloudflare" && it.type == DnsType.DOH3 })
        profiles.filter { it.type == DnsType.DOH3 }.forEach { assertTrue(ProfileValidation.isUsable(it)) }
    }
}
