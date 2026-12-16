package app.perfectdnsmanager.util

import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** QUIC supplies no SSLSocket. Validate the chain and the resolver name separately. */
object TlsTrust {

    private val systemTrustManager: X509TrustManager get() = DnsTls.trustManager

    /** TrustManager qui valide la chaîne (CA système) PUIS le hostname attendu. */
    fun forHost(expectedHost: String): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Client authentication is not supported by this server trust manager")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("Missing server certificate")
            if (expectedHost.isBlank()) throw CertificateException("Missing resolver hostname")
            val tm = systemTrustManager
            // authType="UNKNOWN" et NON celui passé par kwik ("RSA") : sinon le
            // validateur exige un KeyUsage keyEncipherment, absent des certs
            // ECDSA/TLS1.3 modernes → rejet à tort. "UNKNOWN" valide la chaîne
            // (racine + expiration) sans ce contrôle spécifique. (Prouvé JVM.)
            try {
                tm.checkServerTrusted(chain, "UNKNOWN")
            } catch (rejected: CertificateException) {
                // agent15 4.0 inspects this cause using getReason(), added in API 24.
                // On older Android preserve rejection without passing that unsupported
                // cause into its QUIC receive thread (which would crash the process).
                if (android.os.Build.VERSION.SDK_INT < 24 &&
                    rejected.cause is java.security.cert.CertPathValidatorException) {
                    throw CertificateException("Server certificate chain validation failed")
                }
                throw rejected
            }
            // Compense le "UNKNOWN" (qui saute le contrôle EKU) : on exige
            // explicitement l'usage serverAuth (ou aucun EKU) sur le leaf.
            val eku = leaf.extendedKeyUsage
            if (eku != null && !eku.contains("1.3.6.1.5.5.7.3.1") && !eku.contains("2.5.29.37.0"))
                throw CertificateException("cert non destiné à l'auth serveur (EKU)")
            if (!hostnameMatches(leaf, expectedHost))
                throw CertificateException("hostname mismatch for $expectedHost")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            systemTrustManager.acceptedIssuers
    }

    /**
     * Active la vérification du nom d'hôte sur un [SSLSocket].
     *
     * Sans cet appel, un `SSLSocket` issu de `SSLSocketFactory.getDefault()`
     * valide la CHAÎNE mais PAS le nom : n'importe quel certificat valide, émis
     * pour n'importe quel domaine, est accepté. C'est le piège Java classique.
     */
    fun enableHostnameVerification(socket: SSLSocket) {
        if (android.os.Build.VERSION.SDK_INT < 24) return // Caller also verifies the peer after handshake.
        val params = socket.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        socket.sslParameters = params
    }

    /** DNS or IP subject alternative names only. Wildcards cover a single DNS label. */
    fun hostnameMatches(cert: X509Certificate, host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val ipv4 = ProfileValidation.isIpv4(h)
        val ip = ipv4 || ProfileValidation.isIpv6(h)
        if (!ip && !ProfileValidation.isHostname(h)) return false
        return try {
            cert.subjectAlternativeNames?.any { san ->
                if (san.size < 2) false
                else if (ip && (san[0] as? Int) == 7) {
                    val value = san[1] as? String
                    if (ipv4) value == h
                    else value != null && ProfileValidation.isIpv6(value) &&
                        java.net.InetAddress.getByName(value) == java.net.InetAddress.getByName(h)
                } else if (!ip && (san[0] as? Int) == 2) {
                    val pattern = (san[1] as? String)?.lowercase()?.trimEnd('.')
                    pattern != null && matchesDnsName(h, pattern)
                } else false
            } == true
        } catch (_: Exception) { false }
    }

    private fun matchesDnsName(host: String, pattern: String): Boolean {
        if (pattern == host) return true
        if (pattern.startsWith("*.")) {
            val suffix = pattern.substring(1) // ".example.com"
            val idx = host.indexOf('.')
            return idx > 0 && host.substring(idx) == suffix && !host.substring(0, idx).contains('*')
        }
        return false
    }
}
