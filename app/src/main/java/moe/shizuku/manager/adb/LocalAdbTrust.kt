package moe.shizuku.manager.adb

import android.os.Build
import androidx.annotation.RequiresApi
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/**
 * Only for the on-device Android 11+ wireless debugging clients.
 * Android generates ephemeral self-signed certificates. The pairing protocol
 * authenticates the code separately. A self-signature alone proves no identity.
 * Never install this policy on a public DNS or HTTP connection.
 */
@RequiresApi(Build.VERSION_CODES.R)
internal object LocalAdbTrust : X509ExtendedTrustManager() {
    const val HOST = "127.0.0.1"

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
        if (socket == null || !socket.isConnected || socket.isClosed ||
            socket.inetAddress?.hostAddress != HOST || !socket.localAddress.isLoopbackAddress) {
            throw CertificateException("Local ADB requires a connected loopback socket")
        }
        val server = chain?.singleOrNull() ?: throw CertificateException("Expected one ADB certificate")
        if (server.subjectX500Principal != server.issuerX500Principal) {
            throw CertificateException("Expected a self-signed ADB certificate")
        }
        server.checkValidity()
        try {
            server.verify(server.publicKey)
        } catch (failure: GeneralSecurityException) {
            throw CertificateException("Invalid local ADB certificate signature", failure)
        }
    }

    private fun unsupported(): Nothing = throw CertificateException("Only a local ADB client socket is supported")

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit = unsupported()
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?): Unit = unsupported()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit = unsupported()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?): Unit = unsupported()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?): Unit = unsupported()
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
