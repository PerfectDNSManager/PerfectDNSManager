package app.perfectdnsmanager

import app.perfectdnsmanager.data.UpdateChannel.*
import org.junit.Assert.*
import org.junit.Test

class UpdateChannelTest {
    @Test fun classicPackageOnlyAcrossChannels() {
        for (target in listOf(STABLE, BETA)) {
            assertTrue(target.accepts("app.perfectdnsmanager", "lite", target.channel, false))
            assertTrue(target.accepts("app.perfectdnsmanager.design", "lite", target.channel, true))
            for (suffix in listOf(".beta", ".advanced", ".advanced.beta", ".design")) {
                assertFalse(target.accepts("app.perfectdnsmanager$suffix", "lite", target.channel, false))
            }
            assertFalse(target.accepts("app.perfectdnsmanager", "advanced", target.channel, false))
            assertFalse(target.accepts("app.perfectdnsmanager", null, target.channel, false))
            assertFalse(target.accepts("app.perfectdnsmanager", "lite", if (target == BETA) "stable" else "beta", false))
        }
    }

    @Test fun classicReleaseFeedsAndVersionFormats() {
        assertEquals("latest", STABLE.path)
        assertEquals("latest.apk", STABLE.asset)
        assertEquals("tags/latest-beta", BETA.path)
        assertEquals("PerfectDNSManager-latest-beta.apk", BETA.asset)
        val marker = "Build actuel : **v2.4.21-beta.1**"
        assertEquals("2.4.21", STABLE.version("v2.4.21", marker, false, false))
        assertEquals("2.4.21-beta.1", BETA.version("latest-beta", marker, true, false))
        assertNull(STABLE.version("v2.4.21-beta.1", "", false, false))
        assertNull(STABLE.version("v2.4.21", "", true, false))
        assertNull(BETA.version("latest-beta", marker, true, true))
        assertNull(BETA.version("latest-beta", marker, false, false))
        assertNull(BETA.version("latest-lite-beta", marker, true, false))
        assertNull(BETA.version("latest-beta", "Build actuel : v2.4.21-beta.1oops", true, false))
    }
}
