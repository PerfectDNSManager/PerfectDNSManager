package app.perfectdnsmanager

import app.perfectdnsmanager.util.*
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.*
import java.net.InetAddress

class NetworkAuditTest {
    private val query = DnsWire.buildQuery("example.org", 998)

    @Test fun onlySuccessfulResolutionsCanWinTheBenchmark() {
        val response = Message(query).apply { header.setFlag(Flags.QR.toInt()) }
        fun success() = DnsTester.isSuccessfulProbe(query, response.toWire(), "example.org")
        assertFalse(success())
        response.addRecord(ARecord(response.question.name, DClass.IN, 60,
            InetAddress.getByName("192.0.2.1")), Section.ANSWER)
        assertTrue(success())
        for (error in listOf(Rcode.SERVFAIL, Rcode.REFUSED, Rcode.NXDOMAIN)) {
            response.header.rcode = error
            assertFalse(success())
        }
        response.header.rcode = Rcode.NOERROR
        response.header.setFlag(Flags.TC.toInt())
        assertFalse(success())
    }

    @Test fun dohKeepsPersonalPathAndEnforcesContentAndLength() {
        val req = DohTransport.request("https://1.1.1.1:8443/user%2Fbox?key=a%2Bb", query)
        assertEquals("https://cloudflare-dns.com:8443/user%2Fbox?key=a%2Bb", req.url.toString())
        assertThrows(IllegalArgumentException::class.java) {
            DohTransport.request("http://1.1.1.1", query)
        }
        fun read(size: Int, type: String = "Application/DNS-Message; charset=binary") =
            Response.Builder().request(req).protocol(Protocol.HTTP_2).code(200).message("OK")
                .header("Content-Type", type).body(ByteArray(size).toResponseBody()).build()
                .use { DohTransport.readResponse(it) }
        assertEquals(8192, read(8192)!!.size)
        assertNull(read(8193))
        assertNull(read(11))
        assertNull(read(128, "text/html"))
    }

    @Test fun ooklaUsesTlsHostAndDeduplicatesValidEntries() {
        val servers = OoklaServer.parse("""[
          {"id":"1","host":"a.ooklaserver.net:8080","url":"http://legacy.test/speedtest/upload.php"},
          {"id":1,"host":"another.test","url":"https://another.test/upload.php"},
          {"id":2,"host":"user@other.test","url":"http://legacy.test/upload.php"},
          {"id":3,"host":"no-path.test"},null
        ]""")
        assertEquals("https://a.ooklaserver.net:8080/speedtest/upload.php", servers.single().url)
    }

    @Test fun uploadStreamsExactPayloadAndStopsBetweenChunks() {
        val size = 131075
        val sink = Buffer()
        var sent = 0L
        SpeedUpload(size) { sent += it }.writeTo(sink)
        assertEquals(size.toLong(), sent)
        assertArrayEquals(ByteArray(size) { it.toByte() }, sink.readByteArray())
        assertThrows(java.io.InterruptedIOException::class.java) {
            SpeedUpload(size, { sink.size == 0L }).writeTo(sink)
        }
        assertEquals(65536L, sink.size)
    }
}
