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
}
