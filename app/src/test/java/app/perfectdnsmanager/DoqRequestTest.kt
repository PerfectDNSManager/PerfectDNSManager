package app.perfectdnsmanager

import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.DoqRequest
import org.junit.Assert.*
import org.junit.Test
import tech.kwik.core.impl.Role
import tech.kwik.core.stream.FlowControl
import java.io.ByteArrayOutputStream

class DoqRequestTest {
    private val flow = FlowControl(Role.Client, 65536, 65536, 65536, 65536)

    @Test fun writeAndFinAreQueuedBeforeTheSenderCanDrainTheStream() {
        val events = mutableListOf<String>()
        val output = object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                assertTrue(Thread.holdsLock(flow))
                events.add("data")
                super.write(bytes, offset, length)
            }

            override fun close() {
                assertTrue(Thread.holdsLock(flow))
                events.add("fin")
                super.close()
            }
        }
        val payload = ByteArray(DnsMessages.MAX_BYTES).apply { this[lastIndex] = 28 }
        DoqRequest.enqueue(flow, output, payload)
        assertFalse(Thread.holdsLock(flow))
        assertEquals(listOf("data", "fin"), events)
        assertArrayEquals(payload, DnsMessages.readFrame(output.toByteArray().inputStream()))
    }

    @Test fun invalidRequestsAreRejectedBeforeWritingAnyBytes() {
        val output = ByteArrayOutputStream()
        for (invalid in listOf(ByteArray(11), ByteArray(DnsMessages.MAX_BYTES + 1), ByteArray(12).apply { this[1] = 1 })) {
            assertThrows(IllegalArgumentException::class.java) { DoqRequest.enqueue(flow, output, invalid) }
        }
        assertEquals(0, output.size())
    }
}
