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
    @Test fun defaultHttp3ProfilesHaveValidUniqueIdentities() {
        val profiles = DnsProfile.getDefaultPresets()
        assertEquals(profiles.size, profiles.map { it.id }.distinct().size)
        assertTrue(profiles.any { it.providerName == "Cloudflare" && it.type == DnsType.DOH3 })
        profiles.filter { it.type == DnsType.DOH3 }.forEach { assertTrue(ProfileValidation.isUsable(it)) }
    }
}
