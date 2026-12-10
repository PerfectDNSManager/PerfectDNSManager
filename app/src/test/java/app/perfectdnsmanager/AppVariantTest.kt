package app.perfectdnsmanager
import app.perfectdnsmanager.data.AppVariant
import org.junit.Assert.*
import org.junit.Test
class AppVariantTest {
    private val variants = listOf("lite", "advanced").flatMap { e -> listOf("stable", "beta").map { AppVariant(e,it) } }
    @Test fun fourPackagesAndChannelsAreDisjoint() {
        assertEquals(4, variants.map { it.packageName() }.toSet().size)
        assertEquals(4, variants.map { it.tag }.toSet().size)
        assertEquals(4, variants.map { it.asset }.toSet().size)
        assertEquals("app.perfectdnsmanager", AppVariant("lite","stable").packageName())
        assertEquals("app.perfectdnsmanager.advanced.beta", AppVariant("advanced","beta").packageName())
    }
    @Test fun wrongIdentityOrMetadataCannotCrossUpdateChannels() {
        for (target in variants) for (other in variants) {
            assertEquals(target == other, target.accepts(other.packageName(),other.edition,other.channel))
            assertFalse(target.accepts(other.packageName(),other.edition,null))
            assertFalse(target.accepts(other.packageName(true),other.edition,other.channel))
            assertEquals(target == other, target.accepts(other.packageName(true),other.edition,other.channel,true))
        }
    }
    @Test fun legacyBetaKeepsHistoricalPackageAndUpdatePointer() {
        val legacy = AppVariant("lite", "beta", true)
        assertEquals("app.perfectdnsmanager", legacy.packageName())
        assertEquals("latest-beta", legacy.tag)
        assertEquals("PerfectDNSManager-latest-beta.apk", legacy.asset)
        assertTrue(legacy.accepts("app.perfectdnsmanager", "lite", "beta"))
        assertFalse(legacy.accepts("app.perfectdnsmanager.beta", "lite", "beta"))
        assertFalse(legacy.accepts("app.perfectdnsmanager", "lite", "stable"))
        assertFalse(AppVariant("lite", "beta").accepts(legacy.packageName(), "lite", "beta"))
    }
}
