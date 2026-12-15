package app.perfectdnsmanager.util

import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.InterruptedIOException
import java.net.URI

internal data class OoklaServer(
    val id: Int,
    val displayName: String,
    val country: String,
    val url: String
) {
    companion object {
        // The API's legacy "url" often uses HTTP. "host" supplies the TLS authority.
        fun parse(json: String): List<OoklaServer> = JsonParser.parseString(json).asJsonArray
            .asSequence().mapNotNull { item ->
                runCatching {
                    val obj = item.asJsonObject
                    fun field(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString
                        ?.trim()?.takeIf { it.isNotEmpty() }
                    val id = field("id")?.toIntOrNull() ?: return@runCatching null
                    val host = field("host") ?: return@runCatching null
                    val authority = URI("https://$host")
                    require(authority.rawAuthority == host && authority.rawUserInfo == null &&
                        ProfileValidation.isHostname(requireNotNull(authority.host)) &&
                        (authority.port == -1 || authority.port in 1..65535))
                    val path = URI(requireNotNull(field("url"))).rawPath
                    require(path.startsWith('/') && path.endsWith("/upload.php"))
                    OoklaServer(id, field("sponsor") ?: field("name") ?: host,
                        field("cc") ?: field("country").orEmpty(), "https://$host$path")
                }.getOrNull()
            }.distinctBy { it.id }.take(10).toList()
    }
}

/** Reuse the same 64 KiB pattern across all workers, including the last partial chunk. */
internal class SpeedUpload(
    private val size: Int,
    private val active: () -> Boolean = { true },
    private val onWrite: (Long) -> Unit = {}
) : RequestBody() {
    private companion object {
        val chunk = ByteArray(65536) { it.toByte() }
        val binary = "application/octet-stream".toMediaType()
    }

    override fun contentType() = binary
    override fun contentLength() = size.toLong()

    override fun writeTo(sink: BufferedSink) {
        var remaining = size
        while (remaining > 0) {
            if (!active()) throw InterruptedIOException("Speed test stopped")
            val count = minOf(chunk.size, remaining)
            sink.write(chunk, 0, count)
            sink.flush()
            onWrite(count.toLong())
            remaining -= count
        }
    }
}
