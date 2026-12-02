package app.perfectdnsmanager

import app.perfectdnsmanager.data.EditionUpdatePolicy
import org.junit.Assert.*
import org.junit.Test

class EditionUpdatePolicyTest {
    @Test fun channelsAndAssetsCannotOverlap() {
        val lite = EditionUpdatePolicy("lite"); val advanced = EditionUpdatePolicy("advanced")
        val tags = listOf(lite.tag(false), lite.tag(true), advanced.tag(false), advanced.tag(true))
        assertEquals(4, tags.toSet().size)
        assertFalse(tags.contains("latest-beta"))
        assertEquals("latest-lite", lite.tag(false))
        assertEquals("PerfectDNSManager-Advanced-latest-beta.apk", advanced.asset(true))
        assertNotEquals(lite.asset(false), advanced.asset(false))
    }
    @Test fun missingOrForeignEditionIsRejectedEvenWithSamePackageAndSigner() {
        for (name in listOf("lite", "advanced")) {
            val policy = EditionUpdatePolicy(name)
            assertTrue(policy.acceptEdition(name)); assertFalse(policy.acceptEdition(null))
            assertFalse(policy.acceptEdition(if (name == "lite") "advanced" else "lite"))
            assertFalse(policy.acceptVersion("latest-beta")); assertFalse(policy.acceptVersion(""))
            assertTrue(policy.acceptVersion("2.4.16-beta.1")); assertTrue(policy.acceptVersion("2.4.16"))
        }
    }
}
