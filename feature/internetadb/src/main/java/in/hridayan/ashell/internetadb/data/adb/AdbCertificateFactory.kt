package `in`.hridayan.ashell.internetadb.data.adb

import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Date
import java.util.concurrent.TimeUnit

private const val RSA_KEY_BITS = 2048
private const val CERT_YEARS_VALID = 20L
private const val DAYS_PER_YEAR = 365L
private const val SERIAL_BIT_LENGTH = 64
private const val CERT_SUBJECT = "CN=aShellYou-InternetADB"
private const val SIGN_ALGO = "SHA256withRSA"

/** Generates and decodes self-signed X.509 RSA certificates compatible with Android `adbd` auth. */
internal object AdbCertificateFactory {

    fun generateSelfSignedPair(): Pair<PrivateKey, Certificate> {
        val rng = SecureRandom()
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(RSA_KEY_BITS, rng)
        val kp = generator.generateKeyPair()

        val now = Date()
        val expires = Date(now.time + TimeUnit.DAYS.toMillis(CERT_YEARS_VALID * DAYS_PER_YEAR))
        val owner = X500Name(CERT_SUBJECT)
        val algoId = AlgorithmId.get(SIGN_ALGO)

        val info = X509CertInfo().apply {
            set(X509CertInfo.VERSION, CertificateVersion(CertificateVersion.V3))
            set(X509CertInfo.SERIAL_NUMBER, CertificateSerialNumber(BigInteger(SERIAL_BIT_LENGTH, rng)))
            set(X509CertInfo.ALGORITHM_ID, CertificateAlgorithmId(algoId))
            set(X509CertInfo.SUBJECT, CertificateSubjectName(owner))
            set(X509CertInfo.ISSUER, CertificateIssuerName(owner))
            set(X509CertInfo.KEY, CertificateX509Key(kp.public))
            set(X509CertInfo.VALIDITY, CertificateValidity(now, expires))
        }
        val cert = X509CertImpl(info).apply {
            sign(kp.private, SIGN_ALGO)
        }
        return kp.private to cert
    }

    fun tryDecodePair(privB64: String, certB64: String): Pair<PrivateKey, Certificate>? = try {
        val privBytes = Base64.getDecoder().decode(privB64)
        val certBytes = Base64.getDecoder().decode(certB64)
        val priv = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privBytes))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(certBytes.inputStream())
        priv to cert
    } catch (_: Exception) {
        null
    }
}
