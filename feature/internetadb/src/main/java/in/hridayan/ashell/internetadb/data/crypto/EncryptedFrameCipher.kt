package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val AES_ALGORITHM = "AES"
private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
private const val AES_KEY_SIZE_BYTES = 32
private const val GCM_TAG_BITS = 128
private const val GCM_TAG_BYTES = 16
private const val NONCE_BYTES = 12
private const val COUNTER_BYTES = 8
private val PREFIX_C2H = byteArrayOf(0x43, 0x32, 0x48, 0x01)
private val PREFIX_H2C = byteArrayOf(0x48, 0x32, 0x43, 0x01)

/** Independent 256-bit directional session keys and pre-KCP authentication key. */
data class DirectionalSessionKeys(
    val c2hKey: ByteArray,
    val h2cKey: ByteArray,
    val preKcpKey: ByteArray,
    val sessionCookie: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DirectionalSessionKeys) return false
        return c2hKey.contentEquals(other.c2hKey) &&
            h2cKey.contentEquals(other.h2cKey) &&
            preKcpKey.contentEquals(other.preKcpKey) &&
            sessionCookie.contentEquals(other.sessionCookie)
    }

    override fun hashCode(): Int {
        var result = c2hKey.contentHashCode()
        result = 31 * result + h2cKey.contentHashCode()
        result = 31 * result + preKcpKey.contentHashCode()
        result = 31 * result + sessionCookie.contentHashCode()
        return result
    }
}

/**
 * Directional AES-256-GCM frame cipher enforcing monotonic 64-bit counter nonces and strict
 * anti-replay protection per session direction.
 */
class EncryptedFrameCipher private constructor(
    txKeyBytes: ByteArray,
    rxKeyBytes: ByteArray,
    private val txPrefix: ByteArray,
    private val rxPrefix: ByteArray
) {
    private val txKey = SecretKeySpec(validateKey(txKeyBytes), AES_ALGORITHM)
    private val rxKey = SecretKeySpec(validateKey(rxKeyBytes), AES_ALGORITHM)
    private val txLock = Any()
    private val rxLock = Any()
    private val txCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    private val rxCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    private var txCounter = 0L
    private var lastRxCounter = 0L

    fun encrypt(plaintext: ByteArray, aad: ByteArray = ByteArray(0)): Result<ByteArray> =
        synchronized(txLock) {
            if (txCounter == Long.MAX_VALUE) {
                return Result.failure(
                    InternetAdbException(InternetAdbError.ProtocolViolation("Session counter exhausted"))
                )
            }
            val nextCounter = ++txCounter
            val iv = buildNonce(txPrefix, nextCounter)
            val cipherText = try {
                txCipher.init(Cipher.ENCRYPT_MODE, txKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                if (aad.isNotEmpty()) txCipher.updateAAD(aad)
                txCipher.doFinal(plaintext)
            } catch (e: GeneralSecurityException) {
                return Result.failure(
                    InternetAdbException(InternetAdbError.ProtocolViolation("Encrypt failure"), cause = e)
                )
            }
            val wire = ByteBuffer.allocate(COUNTER_BYTES + cipherText.size)
                .order(ByteOrder.BIG_ENDIAN)
                .putLong(nextCounter)
                .put(cipherText)
                .array()
            Result.success(wire)
        }

    fun decrypt(packet: ByteArray, aad: ByteArray = ByteArray(0)): Result<ByteArray> =
        synchronized(rxLock) {
            if (packet.size < COUNTER_BYTES + GCM_TAG_BYTES) {
                return Result.failure(
                    InternetAdbException(InternetAdbError.ProtocolViolation("Ciphertext packet truncated"))
                )
            }
            val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
            val counter = buffer.long
            if (counter <= lastRxCounter) {
                return Result.failure(
                    InternetAdbException(InternetAdbError.ProtocolViolation("Replayed or out-of-order counter"))
                )
            }
            val cipherText = ByteArray(packet.size - COUNTER_BYTES)
            buffer.get(cipherText)
            val iv = buildNonce(rxPrefix, counter)
            val plaintext = try {
                rxCipher.init(Cipher.DECRYPT_MODE, rxKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                if (aad.isNotEmpty()) rxCipher.updateAAD(aad)
                rxCipher.doFinal(cipherText)
            } catch (e: GeneralSecurityException) {
                return Result.failure(
                    InternetAdbException(InternetAdbError.ProtocolViolation("AEAD verification failed"), cause = e)
                )
            }
            lastRxCounter = counter
            Result.success(plaintext)
        }

    private fun buildNonce(prefix: ByteArray, counter: Long): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(prefix)
            .putLong(counter)
            .array()

    companion object {
        fun forClient(keys: DirectionalSessionKeys): EncryptedFrameCipher = EncryptedFrameCipher(
            txKeyBytes = keys.c2hKey,
            rxKeyBytes = keys.h2cKey,
            txPrefix = PREFIX_C2H,
            rxPrefix = PREFIX_H2C
        )

        fun forHost(keys: DirectionalSessionKeys): EncryptedFrameCipher = EncryptedFrameCipher(
            txKeyBytes = keys.h2cKey,
            rxKeyBytes = keys.c2hKey,
            txPrefix = PREFIX_H2C,
            rxPrefix = PREFIX_C2H
        )

        private fun validateKey(bytes: ByteArray): ByteArray {
            require(bytes.size == AES_KEY_SIZE_BYTES) { "Expected $AES_KEY_SIZE_BYTES-byte AES key" }
            return bytes
        }
    }
}
