package app.perfectdnsmanager.util

import tech.kwik.core.QuicClientConnection
import tech.kwik.core.QuicStream
import tech.kwik.core.impl.QuicClientConnectionImpl
import tech.kwik.core.stream.FlowControl
import tech.kwik.core.stream.SendBuffer
import java.io.OutputStream
import java.nio.ByteBuffer

/** One DNS query per fresh, bidirectional DoQ stream (RFC 9250 §4.2). */
internal object DoqRequest {
    fun send(connection: QuicClientConnection, stream: QuicStream, query: ByteArray) {
        val flow = (connection as QuicClientConnectionImpl).flowController
        enqueue(flow, stream.outputStream, query)
    }

    internal fun enqueue(flow: FlowControl, output: OutputStream, query: ByteArray) {
        require(query.size in 12..DnsMessages.MAX_BYTES && query.size + 2 <= SendBuffer.DEFAULT_MAX_BUFFER_SIZE)
        require(query[0] == 0.toByte() && query[1] == 0.toByte())
        val frame = ByteBuffer.allocate(query.size + 2).putShort(query.size.toShort()).put(query).array()

        // Kwik 0.12.5 schedules a send as soon as write() returns. Its sender takes
        // this monitor in getFlowControlLimit() before draining the stream buffer.
        // Queue FIN with the last bytes: some resolvers ignore a separate empty FIN.
        // Only a fresh stream and a bounded write here. Never wait for stream credit
        // or read a response while holding the connection's flow-control monitor.
        synchronized(flow) {
            output.write(frame)
            output.close()
        }
    }
}
