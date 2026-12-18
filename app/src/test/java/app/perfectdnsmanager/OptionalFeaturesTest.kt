package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ProfileValidation
import org.junit.Assert.*
import org.junit.Test

class OptionalFeaturesTest {
    @Test fun optionalProfilesAreAvailable() {
        assertTrue(DnsProfile.getDefaultPresets().any { it.type == DnsType.UNBOUND })
        assertTrue(ProfileValidation.isValidPrimary(DnsType.UNBOUND, "unbound://one.one.one.one"))
        assertTrue(ProfileValidation.isValidPrimary(DnsType.UNBOUND, UnboundMode.RECURSIVE_ENDPOINT))
    }
    @Test fun importingAdvancedPreferencesRetainsOptIns() {
        val parsed = ConfigValidation.parse("""{"settings":{"antidpi_enabled":true,"show_unbound_dns":true},"dnsPrefilter":{"enabled":true,"builtin":true,"blocked":"","allowed":""}}""")
        assertTrue(parsed.has("dnsPrefilter"))
        assertTrue(parsed.getAsJsonObject("settings").has("antidpi_enabled"))
    }
    @Test fun personalUnboundProfileIsUsable() {
        val entry = ProfileDocument.parse("""[{"id":99199,"providerName":"Personal","name":"Local","type":"UNBOUND","primary":"unbound://one.one.one.one","isCustom":true}]""").entries.single()
        assertFalse(entry.hidden)
        assertEquals("UNBOUND", entry.raw.get("type").asString)
    }
}
