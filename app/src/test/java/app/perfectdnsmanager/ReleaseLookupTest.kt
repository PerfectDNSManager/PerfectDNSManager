package app.perfectdnsmanager

import app.perfectdnsmanager.data.ReleaseLookup
import app.perfectdnsmanager.data.UpdateChannel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReleaseLookupTest {
    @Test fun failedFeedCannotConfirmUpToDate() = runBlocking {
        suspend fun query(stable: Int?, beta: Int?) = ReleaseLookup.check(true,
            { if (it == UpdateChannel.STABLE) stable else beta }, Int::compareTo)
        assertEquals(ReleaseLookup(11, false), query(11, null))
        assertEquals(ReleaseLookup(30, false), query(null, 30))
        assertEquals(ReleaseLookup<Int>(null, false), query(null, null))
        assertEquals(ReleaseLookup(30, true), query(11, 30))
        assertEquals(ReleaseLookup(31, true), query(31, 30))
    }
    @Test fun stableOnlyDoesNotReadBeta() = runBlocking {
        val result = ReleaseLookup.check(false, { channel ->
            assertEquals(UpdateChannel.STABLE, channel)
            11
        }, Int::compareTo)
        assertEquals(ReleaseLookup(11, true), result)
    }
}
