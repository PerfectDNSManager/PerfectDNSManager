package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ProfileValidation
import org.junit.Assert.*
import org.junit.Test

class EditionFeaturesTest {
    @Test fun optionalProfilesFollowTheCompiledEdition() {
        assertEquals(BuildConfig.PDM_ADVANCED, DnsProfile.getDefaultPresets().any { it.type == DnsType.UNBOUND })
        assertEquals(BuildConfig.PDM_ADVANCED, ProfileValidation.isValidPrimary(DnsType.UNBOUND, "unbound://one.one.one.one"))
        assertEquals(BuildConfig.PDM_ADVANCED, ProfileValidation.isValidPrimary(DnsType.UNBOUND, UnboundMode.RECURSIVE_ENDPOINT))
    }
    @Test fun importingAdvancedPreferencesCannotEnableThemInLite() {
        val parsed = ConfigValidation.parse("""{"settings":{"antidpi_enabled":true,"show_unbound_dns":true},"dnsPrefilter":{"enabled":true,"builtin":true,"blocked":"","allowed":""}}""")
        assertEquals(BuildConfig.PDM_ADVANCED, parsed.has("dnsPrefilter"))
        assertEquals(BuildConfig.PDM_ADVANCED, parsed.getAsJsonObject("settings").has("antidpi_enabled"))
    }
    @Test fun unsupportedPersonalUnboundProfileIsRetainedForRecovery() {
        val entry = ProfileDocument.parse("""[{"id":99199,"providerName":"Personal","name":"Local","type":"UNBOUND","primary":"unbound://one.one.one.one","isCustom":true}]""").single()
        assertEquals(!BuildConfig.PDM_ADVANCED, entry.hidden)
        assertEquals("UNBOUND", entry.raw.get("type").asString)
    }
    @Test fun migrationPackageIdentitiesRemainStable() {
        assertEquals("app.perfectdnsmanager", AppVariant("lite", "beta", true).packageName())
        assertEquals("app.perfectdnsmanager.beta", AppVariant("lite", "beta").packageName())
        assertEquals("app.perfectdnsmanager.advanced.beta", AppVariant("advanced", "beta").packageName())
    }
}
