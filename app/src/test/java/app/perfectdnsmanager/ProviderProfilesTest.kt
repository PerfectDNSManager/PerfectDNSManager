package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class ProviderProfilesTest {
    @Test fun providerGroupingPreservesPriorityAndKeepsOperatorsLast() {
        val template = DnsProfile.getDefaultPresets().first()
        val rows = listOf("ISP", "Z", "ControlD", "A", "dns.sb", "Cloudflare", "Z").mapIndexed { i, name ->
            template.copy(id = i.toLong(), providerName = name, isOperatorDns = name == "ISP")
        }
        val grouped = ProfileCatalog.groupByProvider(rows)
        assertEquals(listOf("Cloudflare", "ControlD", "dns.sb", "A", "Z", "ISP"), grouped.keys.toList())
        assertEquals(listOf(1L, 6L), grouped.getValue("Z").map { it.id })
        assertTrue(ProfileCatalog.groupByProvider(emptyList()).isEmpty())
    }

    @Test fun europeanProvidersKeepStandardDefaultAndAdblockOptIn() {
        val profiles = DnsProfile.getDefaultPresets()
        for (provider in listOf("DNSForge", "DNS4EU")) {
            val own = profiles.filter { it.providerName == provider }
            assertTrue(own.isNotEmpty())
            assertTrue(own.all(ProfileValidation::isUsable))
            assertEquals("Standard", ProfileCatalog.visible(own.filter { it.type == DnsType.DOH }, false, false).single().name)
            assertFalse(ProfileCatalog.visible(own, false, true).any { it.isAdblock })
            assertEquals(own.count { it.isAdblock }, ProfileCatalog.visible(own, true, true).count { it.isAdblock })
        }
        assertEquals(4, profiles.count { it.providerName == "DNSForge" && it.type == DnsType.DOQ })
        assertFalse(profiles.any { it.providerName == "DNS4EU" && it.type == DnsType.DOQ })
    }
    @Test fun cataloguePriorityAndRetirementPreservePersonalProfiles() {
        val presets = DnsProfile.getDefaultPresets()
        assertEquals(listOf("Cloudflare", "ControlD", "dns.sb"), presets.map { it.providerName }.distinct().take(3))
        assertFalse(presets.any { it.providerName in listOf("Mullvad", "Surfshark", "Quad9") })
        val retired = DnsProfile(id = 1101, providerName = "Surfshark", name = "Standard",
            type = DnsType.DOH, primary = "https://dns.surfsharkdns.com/dns-query")
        assertTrue(ProfileCatalog.isRetiredPreset(retired))
        assertFalse(ProfileCatalog.visible(listOf(retired), true, true).contains(retired))
        val personal = retired.copy(isCustom = true)
        assertFalse(ProfileCatalog.isRetiredPreset(personal))
        assertTrue(ProfileCatalog.visible(listOf(personal), true, true).contains(personal))
    }

    @Test fun fdnOnlyOffersNs0AndNs1OverDohAndDot() {
        val fdn = DnsProfile.getDefaultPresets().filter { it.providerName == "FDN" }
        assertEquals(4, fdn.size)
        assertTrue(fdn.all { !it.isOperatorDns && ProfileValidation.isUsable(it) })
        for (host in listOf("ns0.fdn.fr", "ns1.fdn.fr")) {
            assertTrue(fdn.any { it.type == DnsType.DOH && it.primary == "https://$host/dns-query" })
            assertTrue(fdn.any { it.type == DnsType.DOT && it.primary == host })
        }
    }

    @Test fun oldFdnPresetsCannotReturnThroughBackupsOrOperatorSpeedTests() {
        val old = listOf(1319L, 1320L, 101317L, 101318L).mapIndexed { index, id ->
            val name = "ns${index % 2}"
            DnsProfile(id = id, providerName = "FDN", name = name,
                type = if (index < 2) DnsType.DEFAULT else DnsType.UNBOUND,
                primary = when (index) {
                    0 -> "80.67.169.12"
                    1 -> "80.67.169.40"
                    else -> "unbound://$name.fdn.fr"
                }, isOperatorDns = index < 2)
        }
        assertTrue(old.none(ProfileValidation::isUsable))
        assertTrue(ProfileCatalog.visible(old, true, true).isEmpty())
        assertTrue(BenchmarkProfiles.select(old, true, true, true).isEmpty())
        val personal = old.first().copy(isCustom = true)
        val backup = Gson().toJson(mapOf("profiles" to old + personal, "selectedProfile" to old.first()))
        val restored = ConfigValidation.parse(backup)
        assertFalse(restored.has("selectedProfile"))
        assertTrue(restored.getAsJsonArray("profiles").single().asJsonObject.get("isCustom").asBoolean)
        assertEquals(listOf(personal), BenchmarkProfiles.select(old + personal, true, true, true))
    }

    @Test fun acceptsPersonalControlDAddresses() {
        for (input in listOf("abc12345", " https://dns.controld.com/abc12345/ ",
            "abc12345.dns.controld.com", "tls://abc12345.dns.controld.com:853",
            "quic://abc12345.dns.controld.com:853")) {
            assertEquals("abc12345", ControlDProfiles.resolverId(input))
        }
        assertEquals("AbC123", ControlDProfiles.resolverId("https://dns.controld.com/AbC123"))
    }
    @Test fun keepsControlDDeviceNameAcrossProtocols() {
        // Formats documentés par Control D : /id/appareil en DoH, id-appareil en DoT/DoQ.
        for (input in listOf("https://dns.controld.com/abc12345/living-tv", "h3://dns.controld.com/abc12345/living-tv",
            "abc12345-living-tv.dns.controld.com", "quic://abc12345-living-tv.dns.controld.com",
            "abc12345-living-tv")) {
            assertEquals(input, "abc12345-living-tv", ControlDProfiles.resolverId(input))
        }
        assertEquals("https://dns.controld.com/abc12345/living-tv",
            ControlDProfiles.primary("abc12345-living-tv", DnsType.DOH))
        assertEquals("abc12345-living-tv.dns.controld.com",
            ControlDProfiles.primary("abc12345-living-tv", DnsType.DOT))
    }
    @Test fun personalControlDHttp3KeepsDeviceAndRejectsUnsafeAuthority() {
        assertEquals("h3://dns.controld.com/abc12345/living-tv", ControlDProfiles.primary("abc12345-living-tv", DnsType.DOH3))
        for (url in listOf("h3://dns.controld.com.evil.test/id", "h3://user@dns.controld.com/id", "h3://dns.controld.com:853/id", "h3://dns.controld.com/id?token=x"))
            assertNull(url, ControlDProfiles.resolverId(url))
    }
    @Test fun rejectsWrongHostsAndAmbiguousInputs() {
        for (input in listOf("", "bad id", "-abc", "a".repeat(64),
            "https://dns.controld.com.evil.test/abc12345", "http://dns.controld.com/abc12345",
            "https://user@dns.controld.com/abc12345", "https://dns.controld.com/abc12345?x=1",
            "https://dns.controld.com/abc12345#x", "https://dns.controld.com/a/b/c",
            "quic://abc12345.dns.controld.com:443", "https://dns.controld.com/%61bc12345")) {
            assertNull(input, ControlDProfiles.resolverId(input))
        }
    }
    @Test fun personalProfilesSurviveExportImportValidation() {
        for (type in listOf(DnsType.DOH, DnsType.DOH3, DnsType.DOT, DnsType.DOQ, DnsType.UNBOUND)) {
            val profile = DnsProfile(id = 50001, providerName = "ControlD", name = "My TV",
                type = type, primary = ControlDProfiles.primary("abc12345", type), isCustom = true)
            assertTrue(ProfileValidation.isUsable(profile))
            val json = Gson().toJson(mapOf("profiles" to listOf(profile), "selectedProfile" to profile))
            val imported = ConfigValidation.parse(json).getAsJsonArray("profiles")[0].asJsonObject
            assertEquals(profile.primary, imported.get("primary").asString)
            assertTrue(imported.get("isCustom").asBoolean)
        }
        assertEquals("quic://abc12345.dns.controld.com:853", ControlDProfiles.primary("abc12345", DnsType.DOQ))
    }
    @Test fun xdpIncludesOptionalAdblockResolvers() {
        val all = DnsProfile.getDefaultPresets()
        assertEquals(all.size, all.map { it.id }.distinct().size)
        val xdp = all.filter { it.providerName == "xdp.es" && it.type != DnsType.DOH3 }
        assertEquals(10, xdp.size)
        assertEquals(5, xdp.count { it.isAdblock })
        assertTrue(xdp.all(ProfileValidation::isUsable))
        assertEquals("https://lite.xdp.es/dns-query", xdp.single { it.name == "Standard" && it.type == DnsType.DOH }.primary)
    }
    @Test fun adblockSettingIsIndependentOfVariants() {
        val presets = DnsProfile.getDefaultPresets()
        for (variants in listOf(false, true)) {
            val hidden = ProfileCatalog.visible(presets, false, variants)
            assertFalse(hidden.any { it.isAdblock })
            val shown = ProfileCatalog.visible(presets, true, variants)
            assertEquals(presets.filter { it.isAdblock }.map { it.id }.toSet(), shown.filter { it.isAdblock }.map { it.id }.toSet())
            assertTrue(shown.any { it.providerName == "xdp.es" && it.name == "Standard" })
        }
        assertTrue(presets.all(ProfileValidation::isUsable))
        val custom = DnsProfile(providerName = "ControlD", name = "My profile", type = DnsType.DOH,
            primary = "https://dns.controld.com/abc123", isCustom = true)
        assertTrue(ProfileCatalog.visible(presets + custom, false, false).contains(custom))
        val imported = ConfigValidation.parse("""{"settings":{"allow_adblock_profiles":true}}""")
        assertTrue(imported.getAsJsonObject("settings").get("allow_adblock_profiles").asBoolean)
    }
}
