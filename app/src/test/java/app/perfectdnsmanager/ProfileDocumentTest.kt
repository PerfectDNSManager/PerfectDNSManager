package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class ProfileDocumentTest {
    @Test fun brokenLocalDocumentsAreDistinctFromEmptyLists() {
        assertFalse(ProfileDocument.parse("[]").damaged)
        assertFalse(ProfileDocument.parse("[$unknown]").damaged)
        for (raw in listOf("", "null", "{}", "[", "[null]", "[$unknown,]", "[$unknown]tail")) {
            assertTrue(raw, ProfileDocument.parse(raw).damaged)
        }
        val broken = ProfileDocument.parse("""[$unknown,{"id":11,"isCustom":true""")
        assertTrue(broken.damaged)
        assertEquals(JsonParser.parseString(unknown), broken.entries.single().raw)
    }

    @Test fun profileComparisonRecognizesAlternateSpellingsWithoutIgnoringRealChanges() {
        val ip = DnsProfile(90004, "Demo", "DNS", DnsType.DEFAULT, "1.1.1.1",
            primaryV6 = "2001:db8::1", secondaryV6 = "2001:db8::2", isCustom = true)
        assertTrue(ip.hasSameEndpoint(ip.copy(secondary = "", primaryV6 = "2001:0DB8:0:0:0:0:0:1",
            secondaryV6 = "2001:DB8::2")))
        assertFalse(ip.hasSameEndpoint(ip.copy(secondary = "1.0.0.1")))
        assertFalse(ip.hasSameEndpoint(ip.copy(secondaryV6 = "2001:db8::3")))
        assertFalse(ip.hasSameEndpoint(ip.copy(primaryV6 = null)))
        assertFalse(ip.copy(primaryV6 = "broken").hasSameEndpoint(ip.copy(primaryV6 = "different")))
        val dot = DnsProfile(90005, "Demo", "TLS", DnsType.DOT, "Dns.Example.org", "ALT.example.org")
        assertTrue(dot.hasSameEndpoint(dot.copy(primary = "dns.example.org", secondary = "alt.example.org")))
        val doh = dot.copy(type = DnsType.DOH, primary = "https://dns.example.org/A?id=BB", secondary = null)
        assertTrue(doh.hasSameEndpoint(doh.copy(secondary = " ", secondaryV6 = "")))
        assertFalse(doh.hasSameEndpoint(doh.copy(primary = "https://dns.example.org/a?id=BB")))
        assertFalse(doh.hasSameEndpoint(doh.copy(primary = "https://dns.example.org/A?id=Bb")))
    }

    private val unknown = """{"id":9123,"providerName":"Personal","name":"Future","type":"FUTURE_PROTOCOL","primary":"future://dns.example","isCustom":true,"futureOption":{"keep":"original"}}"""
    @Test fun unknownEnumCannotCrashNormalizationAndRemainsRecoverable() {
        val entry = ProfileDocument.parse("[$unknown]").entries.single()
        assertFalse(ProfileValidation.isUsable(entry.profile)); assertTrue(entry.hidden)
        val valid = DnsProfile.getDefaultPresets().first()
        val saved = ProfileDocument.encode(listOf(valid), listOf(entry.raw))
        val reloaded = ProfileDocument.parse(saved).entries
        assertEquals(2, reloaded.size)
        assertEquals(JsonParser.parseString(unknown), reloaded.single { it.hidden }.raw)
        assertEquals(9123L, ProfileDocument.id(reloaded.single { it.hidden }.raw))
    }
    @Test fun malformedRequiredFieldsAreNotCopiedOrOffered() {
        for (field in listOf("providerName", "name", "type", "primary")) {
            val raw = JsonParser.parseString(unknown).asJsonObject
            raw.add(field, com.google.gson.JsonNull.INSTANCE)
            val entry = ProfileDocument.parse("[$raw]").entries.single()
            assertFalse(ProfileValidation.isUsable(entry.profile)); assertTrue(entry.hidden)
        }
    }
    @Test fun legacyDoqIsStillNormalized() {
        val raw = JsonParser.parseString(unknown).asJsonObject
        raw.addProperty("type", "DOQ"); raw.addProperty("primary", "quic://freedns.controld.com/p0")
        val entry = ProfileDocument.parse("[$raw]").entries.single()
        assertTrue(ProfileValidation.isUsable(entry.profile)); assertFalse(entry.hidden)
        assertEquals("quic://p0.freedns.controld.com", entry.profile!!.primary)
    }
}
