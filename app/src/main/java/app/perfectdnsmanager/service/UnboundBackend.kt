package app.perfectdnsmanager.service

import android.content.Context
import android.os.SystemClock
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.ProfileValidation
import java.io.Closeable
import java.io.File
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import org.xbill.DNS.*

/** Loaded only when an Unbound profile is actually started. */
internal object UnboundNative {
    init { System.loadLibrary("pdm_unbound") }
    external fun create(addresses: Array<String>, ca: String, anchors: String, recursive: Boolean, allowIpv6: Boolean): Long
    external fun resolve(handle: Long, name: String, type: Int): ByteArray?
    external fun destroy(handle: Long)
}

/** Android can temporarily reject all root lookups when the process starts.
 * Unbound then returns a header-only SERVFAIL before it has a delegation.
 * Give only the first recursive lookup one more chance on that same engine.
 */
internal class UnboundStartup(recursive: Boolean) {
    private val first = AtomicBoolean(recursive)

    internal inline fun resolve(
        now: () -> Long = { SystemClock.elapsedRealtime() },
        pause: (Long) -> Unit = { Thread.sleep(it) },
        lookup: () -> ByteArray?
    ): ByteArray? {
        if (!first.get() || !first.compareAndSet(true, false)) return lookup()
        val start = now()
        val packet = lookup() ?: return null
        if (packet.size != 12 || now() - start !in 0L..1000L) return packet
        val header = Header(packet)
        if (!header.getFlag(Flags.QR.toInt()) || header.rcode != Rcode.SERVFAIL ||
            (Section.QUESTION..Section.ADDITIONAL).any { header.getCount(it) != 0 }) return packet
        pause(350)
        return lookup()
    }
}

class UnboundBackend private constructor(handle: Long, private val recursive: Boolean) : Closeable {
    private val nativeHandle = AtomicLong(handle)
    private val startup = UnboundStartup(recursive)
    // Route probes do not populate libunbound's cache. Prime only the selected
    // recursive context, without spending the first user query's retry budget.
    // The usual destroy path cancels an outstanding native request.
    internal fun primeRoot() {
        if (!recursive) return
        val handle = nativeHandle.get()
        if (handle != 0L) UnboundNative.resolve(handle, ".", Type.NS)
    }

    fun query(query: ByteArray): ByteArray? = try {
        require(query.size in 12..DnsMessages.MAX_BYTES)
        val request = Message(query)
        require(request.header.opcode == Opcode.QUERY && !request.header.getFlag(Flags.QR.toInt()) &&
            request.header.getCount(Section.QUESTION) == 1 && request.question.dClass == DClass.IN && request.tsig == null)
        val current = nativeHandle.get()
        if (current == 0L) null else {
            val name = request.question.name.toString()
            val result = startup.resolve {
                if (nativeHandle.get() == current) UnboundNative.resolve(current, name, request.question.type) else null
            }
            result?.let {
                val response = Message(it)
                require(response.header.getFlag(Flags.QR.toInt()) && response.question == request.question)
                response.header.id = request.header.id
                response.removeAllRecords(Section.QUESTION)
                response.addRecord(request.question, Section.QUESTION)
                if (request.header.getFlag(Flags.RD.toInt())) response.header.setFlag(Flags.RD.toInt())
                else response.header.unsetFlag(Flags.RD.toInt())
                response.toWire(DnsMessages.MAX_BYTES)
            }
        }
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    } catch (_: Exception) { null }

    override fun close() { nativeHandle.getAndSet(0L).takeIf { it != 0L }?.let(UnboundNative::destroy) }

    companion object {
        /** Run before establishing the VPN; only the provider hostname uses system bootstrap DNS. */
        fun open(context: Context, endpoint: String): UnboundBackend {
            require(ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.UNBOUND, endpoint))
            val recursive = app.perfectdnsmanager.data.UnboundMode.isRecursive(endpoint)
            val disabled = context.getSharedPreferences("prefs", Context.MODE_PRIVATE).getBoolean("disable_ipv6", false)
            val allowIpv6 = UnboundTransport.allowIpv6(recursive, disabled)
            val addresses = if (recursive) emptyArray() else {
                val uri = URI(endpoint)
                val host = uri.host
                val port = if (uri.port == -1) 853 else uri.port
                app.perfectdnsmanager.util.PhysicalDnsBootstrap.lookup(context, host)
                    .filter { allowIpv6 || it is java.net.Inet4Address }
                    .ifEmpty { throw java.net.UnknownHostException("Cannot resolve Unbound provider on a physical network") }
                    .take(8).map { "${it.hostAddress!!.substringBefore('%')}@$port#$host" }.toTypedArray()
            }
            val dir = File(context.filesDir, "unbound").apply { mkdirs() }
            fun asset(name: String): File {
                val bytes = context.assets.open("unbound/$name").use { it.readBytes() }
                val file = File(dir, name)
                if (!file.exists() || !file.readBytes().contentEquals(bytes)) {
                    val atomic = android.util.AtomicFile(file)
                    val output = atomic.startWrite()
                    try { output.write(bytes); atomic.finishWrite(output) }
                    catch (error: Exception) { atomic.failWrite(output); throw error }
                }
                return file
            }
            val handle = try {
                UnboundNative.create(addresses, if (recursive) "" else asset("cacert.pem").absolutePath,
                    asset("root.key").absolutePath, recursive, allowIpv6)
            } catch (error: LinkageError) {
                throw IllegalStateException("Unbound is unavailable on this device", error)
            }
            check(handle != 0L) { "Unbound initialization failed" }
            return UnboundBackend(handle, recursive)
        }
    }
}
