package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import org.bouncycastle.crypto.AsymmetricCipherKeyPair
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private const val ED25519_KEY_BYTES = 32
private const val PEER_ID_BYTES = 10
private const val DEFAULT_SESSION_ID_LENGTH = InternetAdbConst.SESSION_ID_LENGTH
private const val DEFAULT_PIN_LENGTH = InternetAdbConst.PAIRING_PIN_LENGTH
private const val PIN_RADIX_TEN = 10
private const val UNSIGNED_BYTE_MASK = 0xFF
private val BASE32_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray()

/** Long-term Ed25519 identity keypair owned by a local device for Internet ADB. */
class DeviceIdentity(
    val publicKeyBytes: ByteArray,
    private val privateKeyBytes: ByteArray
) {
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun publicKeyBase64(): String = encoder.encodeToString(publicKeyBytes)

    fun privateKeyBase64(): String = encoder.encodeToString(privateKeyBytes)

    fun peerId(): String = IdentityKeys.derivePeerId(publicKeyBytes)

    fun sign(message: ByteArray): ByteArray {
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(privateKeyBytes, 0))
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }
}

/** Pure-JVM BouncyCastle Ed25519, X25519, hashing, and Base32 utilities. */
object IdentityKeys {
    private val secureRandom = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun generate(): DeviceIdentity {
        val generator = Ed25519KeyPairGenerator()
        generator.init(Ed25519KeyGenerationParameters(secureRandom))
        val pair: AsymmetricCipherKeyPair = generator.generateKeyPair()
        val pub = (pair.public as Ed25519PublicKeyParameters).encoded
        val priv = (pair.private as Ed25519PrivateKeyParameters).encoded
        return DeviceIdentity(pub, priv)
    }

    fun fromEncoded(publicKeyBase64: String, privateKeyBase64: String): DeviceIdentity? = try {
        val pub = decoder.decode(publicKeyBase64)
        val priv = decoder.decode(privateKeyBase64)
        if (pub.size == ED25519_KEY_BYTES && priv.size == ED25519_KEY_BYTES) {
            DeviceIdentity(pub, priv)
        } else {
            null
        }
    } catch (_: IllegalArgumentException) {
        null
    }

    fun verify(publicKeyBytes: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKeyBytes.size != ED25519_KEY_BYTES) return false
        val verifier = Ed25519Signer()
        verifier.init(false, Ed25519PublicKeyParameters(publicKeyBytes, 0))
        verifier.update(message, 0, message.size)
        return verifier.verifySignature(signature)
    }

    fun generateSessionId(length: Int = DEFAULT_SESSION_ID_LENGTH): String =
        randomBytes(length).joinToString("") { byte ->
            BASE32_ALPHABET[(byte.toInt() and UNSIGNED_BYTE_MASK) % BASE32_ALPHABET.size].toString()
        }

    fun generatePinCode(digits: Int = DEFAULT_PIN_LENGTH): String =
        buildString(digits) {
            repeat(digits) { append(secureRandom.nextInt(PIN_RADIX_TEN)) }
        }

    fun derivePeerId(publicKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        return digest.take(PEER_ID_BYTES).joinToString("") { byte ->
            BASE32_ALPHABET[(byte.toInt() and UNSIGNED_BYTE_MASK) % BASE32_ALPHABET.size].toString()
        }
    }

    fun encodeB64(bytes: ByteArray): String = encoder.encodeToString(bytes)

    fun decodeB64(encoded: String): ByteArray? = try {
        decoder.decode(encoded)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also(secureRandom::nextBytes)
}

/** Ephemeral X25519 Diffie-Hellman helpers and CSPRNG accessor shared by handshake sessions. */
internal object EphemeralKeyExchange {
    private val secureRandom = SecureRandom()

    fun generateEphemeralX25519(): AsymmetricCipherKeyPair {
        val generator = X25519KeyPairGenerator()
        generator.init(X25519KeyGenerationParameters(secureRandom))
        return generator.generateKeyPair()
    }

    fun computeX25519SharedSecret(
        privateKey: X25519PrivateKeyParameters,
        remotePublicBytes: ByteArray
    ): ByteArray? = try {
        val remotePublic = X25519PublicKeyParameters(remotePublicBytes, 0)
        val secret = ByteArray(ED25519_KEY_BYTES)
        privateKey.generateSecret(remotePublic, secret, 0)
        if (secret.all { it == 0.toByte() }) null else secret
    } catch (_: IllegalArgumentException) {
        null
    }

    fun randomSource(): SecureRandom = secureRandom
}
