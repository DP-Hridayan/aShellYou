package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

private const val KEY_BYTES = 32
private const val COOKIE_BYTES = 8
private const val TOTAL_HKDF_BYTES = KEY_BYTES * 4 + COOKIE_BYTES
private const val CONTEXT_LABEL = "ashellyou-internet-adb-v1"

internal data class DerivedSessionMaterial(
    val keys: DirectionalSessionKeys,
    val confirmMacKey: ByteArray
)

internal object KeyDerivation {

    fun deriveMaterial(
        sessionId: String,
        clientPub: ByteArray,
        hostPub: ByteArray,
        x25519Secret: ByteArray,
        authSecret: ByteArray
    ): DerivedSessionMaterial {
        val infoBytes = "$CONTEXT_LABEL|$sessionId".toByteArray(StandardCharsets.UTF_8)
        val saltInput = ByteBuffer.allocate(clientPub.size + hostPub.size)
            .put(clientPub)
            .put(hostPub)
            .array()
        val salt = MessageDigest.getInstance("SHA-256").digest(saltInput)
        val ikm = ByteBuffer.allocate(x25519Secret.size + authSecret.size)
            .put(x25519Secret)
            .put(authSecret)
            .array()

        val okm = ByteArray(TOTAL_HKDF_BYTES)
        val hkdf = HKDFBytesGenerator(SHA256Digest())
        hkdf.init(HKDFParameters(ikm, salt, infoBytes))
        hkdf.generateBytes(okm, 0, okm.size)
        ikm.fill(0)

        var offset = 0
        val c2h = okm.copyOfRange(offset, offset + KEY_BYTES).also { offset += KEY_BYTES }
        val h2c = okm.copyOfRange(offset, offset + KEY_BYTES).also { offset += KEY_BYTES }
        val preKcp = okm.copyOfRange(offset, offset + KEY_BYTES).also { offset += KEY_BYTES }
        val cookie = okm.copyOfRange(offset, offset + COOKIE_BYTES).also { offset += COOKIE_BYTES }
        val confirmKey = okm.copyOfRange(offset, offset + KEY_BYTES)
        okm.fill(0)

        return DerivedSessionMaterial(
            keys = DirectionalSessionKeys(c2h, h2c, preKcp, cookie),
            confirmMacKey = confirmKey
        )
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val hmac = HMac(SHA256Digest())
        hmac.init(KeyParameter(key))
        hmac.update(data, 0, data.size)
        val out = ByteArray(hmac.macSize)
        hmac.doFinal(out, 0)
        return out
    }

    fun constantTimeEquals(first: ByteArray, second: ByteArray): Boolean =
        MessageDigest.isEqual(first, second)

    fun authFailure(detail: String): Result<HandshakeStep> =
        failure(InternetAdbError.AuthenticationFailed(), detail)

    fun keyMismatchFailure(detail: String): Result<HandshakeStep> =
        failure(InternetAdbError.PeerKeyMismatch(), detail)

    fun <T> failure(error: InternetAdbError, detail: String): Result<T> =
        Result.failure(InternetAdbException(error, detail))

    fun buildChallengeTranscript(input: ChallengeTranscriptInput): ByteArray =
        input.sessionId.toByteArray() +
            input.clientPub +
            input.clientX25519 +
            input.clientNonce +
            input.hostPub +
            input.hostX25519 +
            input.hostNonce
}

internal data class ChallengeTranscriptInput(
    val sessionId: String,
    val clientPub: ByteArray,
    val clientX25519: ByteArray,
    val clientNonce: ByteArray,
    val hostPub: ByteArray,
    val hostX25519: ByteArray,
    val hostNonce: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChallengeTranscriptInput) return false
        return sessionId == other.sessionId &&
            clientPub.contentEquals(other.clientPub) &&
            clientX25519.contentEquals(other.clientX25519) &&
            clientNonce.contentEquals(other.clientNonce) &&
            hostPub.contentEquals(other.hostPub) &&
            hostX25519.contentEquals(other.hostX25519) &&
            hostNonce.contentEquals(other.hostNonce)
    }

    override fun hashCode(): Int {
        var result = sessionId.hashCode()
        result = 31 * result + clientPub.contentHashCode()
        result = 31 * result + clientX25519.contentHashCode()
        result = 31 * result + clientNonce.contentHashCode()
        result = 31 * result + hostPub.contentHashCode()
        result = 31 * result + hostX25519.contentHashCode()
        result = 31 * result + hostNonce.contentHashCode()
        return result
    }
}
