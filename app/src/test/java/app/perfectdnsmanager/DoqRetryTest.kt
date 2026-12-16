package app.perfectdnsmanager

import app.perfectdnsmanager.service.retryClosedDoqStream
import org.junit.Assert.*
import org.junit.Test
import tech.kwik.core.StreamClosedException

class DoqRetryTest {
    @Test fun lookupRecoversOnceFromClosedStream() {
        var calls = 0
        val answer = byteArrayOf(42)
        val result = retryClosedDoqStream(ByteArray(12)) {
            if (++calls == 1) throw StreamClosedException("closed")
            answer
        }
        assertSame(answer, result)
        assertEquals(2, calls)
    }

    @Test fun repeatedClosureStopsAfterSecondAttempt() {
        var calls = 0
        assertNull(retryClosedDoqStream(ByteArray(12)) {
            calls++
            throw StreamClosedException("closed")
        })
        assertEquals(2, calls)
    }

    @Test fun noRetryOnUpdateResponseOrOtherFailure() {
        for (flags in listOf(0x28, 0x80, 0x20)) {
            var calls = 0
            assertNull(retryClosedDoqStream(ByteArray(12).apply { this[2] = flags.toByte() }) {
                calls++
                throw StreamClosedException("closed")
            })
            assertEquals(1, calls)
        }
        var attempts = 0
        assertNull(retryClosedDoqStream(ByteArray(12)) { attempts++; null })
        assertEquals(1, attempts)
    }
}
