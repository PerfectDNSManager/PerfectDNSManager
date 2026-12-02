package app.perfectdnsmanager

import app.perfectdnsmanager.data.*
import app.perfectdnsmanager.util.ProfileValidation
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class ProfileDocumentTest {
    private val unknown = """{"id":9123,"providerName":"Personal","name":"Future","type":"FUTURE_PROTOCOL","primary":"future://dns.example","isCustom":true,"futureOption":{"keep":"original"}}"""
    @Test fun unknownEnumCannotCrashNormalizationAndRemainsRecoverable() {
        val entry = ProfileDocument.parse("[$unknown]").single()
        assertFalse(ProfileValidation.isUsable(entry.profile)); assertTrue(entry.hidden)
        val valid = DnsProfile.getDefaultPresets().first()
        val saved = ProfileDocument.encode(listOf(valid), listOf(entry.raw))
        val reloaded = ProfileDocument.parse(saved)
        assertEquals(2, reloaded.size)
        assertEquals(JsonParser.parseString(unknown), reloaded.single { it.hidden }.raw)
        assertEquals(9123L, ProfileDocument.id(reloaded.single { it.hidden }.raw))
    }
    @Test fun malformedRequiredFieldsAreNotCopiedOrOffered() {
        for (field in listOf("providerName", "name", "type", "primary")) {
            val raw = JsonParser.parseString(unknown).asJsonObject
            raw.add(field, com.google.gson.JsonNull.INSTANCE)
            val entry = ProfileDocument.parse("[$raw]").single()
            assertFalse(ProfileValidation.isUsable(entry.profile)); assertTrue(entry.hidden)
        }
    }
    @Test fun legacyDoqIsStillNormalized() {
        val raw = JsonParser.parseString(unknown).asJsonObject
        raw.addProperty("type", "DOQ"); raw.addProperty("primary", "quic://freedns.controld.com/p0")
        val entry = ProfileDocument.parse("[$raw]").single()
        assertTrue(ProfileValidation.isUsable(entry.profile)); assertFalse(entry.hidden)
        assertEquals("quic://p0.freedns.controld.com", entry.profile!!.primary)
    }
}
