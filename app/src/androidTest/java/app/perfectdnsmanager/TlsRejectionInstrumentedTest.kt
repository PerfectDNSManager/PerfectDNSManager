package app.perfectdnsmanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.perfectdnsmanager.util.TlsTrust
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import tech.kwik.agent15.engine.impl.TlsClientEngineImpl

@RunWith(AndroidJUnit4::class)
class TlsRejectionInstrumentedTest {
    @Test fun missingServerChainIsRejectedBeforePlatformValidation() {
        val manager = TlsTrust.forHost("resolver.example")
        assertThrows(CertificateException::class.java) { manager.checkServerTrusted(emptyArray(), "RSA") }
        assertThrows(CertificateException::class.java) { manager.checkServerTrusted(null, "UNKNOWN") }
    }

    @Test fun untrustedChainIsRejectedWithoutCrashingQuicErrorReporting() {
        // Public self-signed fixture; no private key is included or trusted.
        val pem = """-----BEGIN CERTIFICATE-----
MIIDLTCCAhWgAwIBAgIUL/Ku280gxmgr8NCVtz0RulnHCmMwDQYJKoZIhvcNAQEL
BQAwJTEjMCEGA1UEAwwacGRtLXVudHJ1c3RlZC10ZXN0LmludmFsaWQwIBcNMjYx
MjAyMTEyNTU3WhgPMjEyNjExMDgxMTI1NTdaMCUxIzAhBgNVBAMMGnBkbS11bnRy
dXN0ZWQtdGVzdC5pbnZhbGlkMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKC
AQEA4T9/2A8lvgf1nhQa183LnQNzd0BIQazl8BQrcTxmwGN0DZq7bcKczT1qL/ZK
qgmTbJ2Ms1pzcvanbAv/whIWm34W9DX1nXjoA1hd1A1sKCJt2JGrFEozijLlrroy
8ZHdP7ET8P9Uwl+X1yxamBAZiTga+yFonqPRybVravsHycPWXUVJWv77WniJ/kV6
BC70/vpmP7UCV6dQOLZ0pfohVVeqN6jowgZqs2fiai9VZeu6lchR8Aun7joYvMv0
UVUVGNSKuH55sBxOhMoSAcQUpPZdQDvjeSAVoL2HP0xkFQkXVQrSCtL048i5PHgh
B2fTrgPB6ijZeyC6aboroims/QIDAQABo1MwUTAdBgNVHQ4EFgQUxfCLCS6A7a2R
AAUepe8y1Jr0aC4wHwYDVR0jBBgwFoAUxfCLCS6A7a2RAAUepe8y1Jr0aC4wDwYD
VR0TAQH/BAUwAwEB/zANBgkqhkiG9w0BAQsFAAOCAQEACX+hwSfH0+5mBzudUxGD
nCXkCkW9dBK9u+Ukj1xRkLK7zNkJi1/6Rn3rLgHMMt0wN9pRRK7Aawxg9s+1QSh/
XXJZ7BrIIFKq7KAqe7jlX3fBVBwQy0mKIRdhlO31gdzCN+eTg6Qp7uYRR5gLSnoL
lZa62mr3bW9e2TFbjWJz4G3cqZM4fs/HZzWMhvMfgnEC7HNb36x6kWg2sV9e3zEh
M5NhkUQ7eNc1e2MuHUY5gUumMlggwTRYULM1VwyN37yAz89P+5cY39hWZ6ZSTMVt
MEyu+EicR1WqJmduhD19fmqaxmci0S6Mghz82HG8tA6ep/wFvsOZPHAUKRKD04hO
Gg==
-----END CERTIFICATE-----
"""
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(pem.byteInputStream()) as X509Certificate
        assertThrows(CertificateException::class.java) {
            app.perfectdnsmanager.util.DnsTls.trustManager.checkServerTrusted(arrayOf(cert), "RSA")
        }
        val rejected = try {
            TlsTrust.forHost("pdm-untrusted-test.invalid").checkServerTrusted(arrayOf(cert), "UNKNOWN")
            fail("A self-signed server certificate must never be accepted")
            throw AssertionError("unreachable")
        } catch (failure: CertificateException) { failure }
        // Exercise the exact dependency path that crashed Android 5 on a real DoQ
        // connection, rather than merely checking the shape of the exception.
        val engine = TlsClientEngineImpl(null, null)
        val report = TlsClientEngineImpl::class.java.getDeclaredMethod("extractReason", CertificateException::class.java)
        report.isAccessible = true
        assertNotNull(report.invoke(engine, rejected))
    }
}
