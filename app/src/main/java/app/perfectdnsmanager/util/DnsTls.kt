package app.perfectdnsmanager.util

import android.content.Context
import app.perfectdnsmanager.R
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Adds three fingerprint-pinned public CA roots missing from old Android stores; never trusts a leaf directly. */
object DnsTls {
    // Only application resources are retained; no Activity context is kept.
    private lateinit var resources: android.content.res.Resources
    fun initialize(context: Context) { this.resources = context.applicationContext.resources }

    private fun manager(store: KeyStore?): X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()

    val trustManager: X509TrustManager by lazy {
        val system = manager(null)
        // Never reintroduce a CA removed from a modern platform trust store.
        // The supplement is strictly for the obsolete Android 5–7 stores.
        if (android.os.Build.VERSION.SDK_INT >= 26) return@lazy system
        // A provider can rebuild this array on each access. Read it once during
        // initialization, and still delegate validation to the live system manager.
        val existing = system.acceptedIssuers.toHashSet()
        val factory = CertificateFactory.getInstance("X.509")
        val anchors = listOf(
            R.raw.isrg_root_x1 to "96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6",
            R.raw.usertrust_ecc to "4ff460d54b9c86dabfbcfc5712e0400d2bed3fbc4d4fbdaa86e06adcd2a9ad7a",
            R.raw.sslcom_ecc to "3417bb06cc6007da1b961c920b8ab4ce3fad820e4aa30b9acbc4a74ebdcebc65"
        ).map { (resource, expected) ->
            val root = resources.openRawResource(resource).use {
                factory.generateCertificate(it) as X509Certificate
            }
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(root.encoded)
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            check(fingerprint == expected && root.basicConstraints >= 0)
            root
        }.filterNot { it in existing }
        if (anchors.isEmpty()) system else {
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null); anchors.forEachIndexed { index, root -> setCertificateEntry("dns-root-$index", root) }
            }
            val supplemental = manager(store)
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    throw CertificateException("DNS TLS is client-only")
                }
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    if (chain.isNullOrEmpty() || authType.isNullOrBlank()) {
                        throw CertificateException("Missing server certificate or authentication type")
                    }
                    try { system.checkServerTrusted(chain, authType) }
                    catch (original: CertificateException) {
                        try { supplemental.checkServerTrusted(chain, authType) }
                        catch (_: CertificateException) { throw original }
                    }
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + anchors.toTypedArray()
            }
        }
    }
    val socketFactory: javax.net.ssl.SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }.socketFactory
    }
}
