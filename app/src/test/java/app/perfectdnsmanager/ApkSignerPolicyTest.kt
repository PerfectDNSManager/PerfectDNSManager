package app.perfectdnsmanager

import app.perfectdnsmanager.util.ApkSignerPolicy
import org.junit.Assert.*
import org.junit.Test

class ApkSignerPolicyTest {
    @Test fun trustsCurrentSignerAndForwardRotationOnly() {
        assertTrue(ApkSignerPolicy.accepts(setOf("old"), setOf("old"), emptySet()))
        assertTrue(ApkSignerPolicy.accepts(setOf("old"), setOf("new"), setOf("old", "new")))
        assertFalse(ApkSignerPolicy.accepts(setOf("new"), setOf("old"), setOf("old")))
        assertFalse(ApkSignerPolicy.accepts(setOf("new"), setOf("other"), setOf("old", "other")))
    }
    @Test fun requiresEverySignerForMultiSignedApks() {
        assertTrue(ApkSignerPolicy.accepts(setOf("a", "b"), setOf("b", "a"), emptySet()))
        assertFalse(ApkSignerPolicy.accepts(setOf("a", "b"), setOf("a"), setOf("a")))
        assertFalse(ApkSignerPolicy.accepts(setOf("a"), setOf("a", "attacker"), setOf("a")))
        assertFalse(ApkSignerPolicy.accepts(emptySet(), emptySet(), emptySet()))
    }
}
