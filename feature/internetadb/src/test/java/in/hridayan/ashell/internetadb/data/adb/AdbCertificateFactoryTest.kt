package `in`.hridayan.ashell.internetadb.data.adb

import `in`.hridayan.ashell.internetadb.data.repository.InternetAdbLoopbackConnector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class AdbCertificateFactoryTest {

    @Test
    fun `generateSelfSignedPair creates valid X509 cert and RSA key compatible with adbd auth`() {
        val (privateKey, certificate) = AdbCertificateFactory.generateSelfSignedPair()

        val encodedPriv = Base64.getEncoder().encodeToString(privateKey.encoded)
        val encodedCert = Base64.getEncoder().encodeToString(certificate.encoded)

        val decoded = AdbCertificateFactory.tryDecodePair(encodedPriv, encodedCert)
        assertNotNull(decoded)
        assertEquals(privateKey, decoded!!.first)
        assertEquals(certificate, decoded.second)

        val x509 = decoded.second as X509Certificate
        x509.verify(x509.publicKey)
        assertTrue(x509.publicKey is RSAPublicKey)

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(decoded.first)
        val token = ByteArray(20) { it.toByte() }
        signer.update(token)
        val sig = signer.sign()
        assertTrue(sig.isNotEmpty())
    }

    @Test
    fun `parseShellMetadata extracts model android version and serial with banner fallback`() {
        val meta = InternetAdbLoopbackConnector.parseShellMetadata(
            lines = listOf("RMX2170", "12", "ABC123"),
            banner = "device::ro.product.model=ignored"
        )
        assertEquals("RMX2170", meta.model)
        assertEquals("12", meta.androidVersion)
        assertEquals("ABC123", meta.serialNumber)

        val fallback = InternetAdbLoopbackConnector.parseShellMetadata(
            lines = emptyList(),
            banner = "device::ro.product.name=RMX2170;ro.product.model=realme 7 Pro;features=shell_v2"
        )
        assertEquals("realme 7 Pro", fallback.model)
        assertEquals("", fallback.androidVersion)
        assertNull(fallback.serialNumber)
    }
}
