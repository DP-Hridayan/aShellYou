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
private const val REPLAY_WINDOW_SIZE = 64

private val PREFIX_INPUT_C2H = byteArrayOf(0x43, 0x32, 0x48, 0x02)
private val PREFIX_INPUT_H2C = byteArrayOf(0x48, 0x32, 0x43, 0x02)
private val PREFIX_MEDIA_C2H = byteArrayOf(0x43, 0x32, 0x48, 0x03)
private val PREFIX_MEDIA_H2C = byteArrayOf(0x48, 0x32, 0x43, 0x03)

/**
 * Domain-separated AES-256-GCM cipher for unordered fast UDP datagram lanes (input & media).
 *
 * Uses a 64-sequence sliding replay bitmap instead of strict monotonic ordering so out-of-order UDP
 * delivery across lanes never causes false anti-replay rejections or IV nonce reuse.
 */
class DatagramFrameCipher private constructor(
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
    private var maxAcceptedSeq = 0L
    private var windowBitmap = 0L

    fun encrypt(plaintext: ByteArray): Result<ByteArray> = synchronized(txLock) {
        if (txCounter == Long.MAX_VALUE) {
            return Result.failure(
                InternetAdbException(InternetAdbError.ProtocolViolation("Datagram counter exhausted"))
            )
        }
        val seq = ++txCounter
        val iv = buildNonce(txPrefix, seq)
        val cipherText = try {
            txCipher.init(Cipher.ENCRYPT_MODE, txKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            txCipher.doFinal(plaintext)
        } catch (e: GeneralSecurityException) {
            return Result.failure(
                InternetAdbException(InternetAdbError.ProtocolViolation("Datagram encrypt failed"), cause = e)
            )
        }
        val wire = ByteBuffer.allocate(COUNTER_BYTES + cipherText.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(seq)
            .put(cipherText)
            .array()
        Result.success(wire)
    }

    fun decrypt(packet: ByteArray): Result<ByteArray> = synchronized(rxLock) {
        if (packet.size < COUNTER_BYTES + GCM_TAG_BYTES) {
            return protocolError("Datagram packet truncated")
        }
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        val seq = buffer.long
        if (!isReplayWindowCandidateLocked(seq)) {
            return protocolError("Stale or replayed datagram sequence")
        }
        val cipherText = ByteArray(packet.size - COUNTER_BYTES)
        buffer.get(cipherText)
        val plaintext = try {
            rxCipher.init(Cipher.DECRYPT_MODE, rxKey, GCMParameterSpec(GCM_TAG_BITS, buildNonce(rxPrefix, seq)))
            rxCipher.doFinal(cipherText)
        } catch (e: GeneralSecurityException) {
            return Result.failure(
                InternetAdbException(InternetAdbError.ProtocolViolation("Datagram AEAD failed"), cause = e)
            )
        }
        markAcceptedLocked(seq)
        Result.success(plaintext)
    }

    private fun isReplayWindowCandidateLocked(seq: Long): Boolean {
        if (seq <= 0L) return false
        if (seq > maxAcceptedSeq) return true
        val diff = maxAcceptedSeq - seq
        return diff < REPLAY_WINDOW_SIZE && (windowBitmap and (1L shl diff.toInt())) == 0L
    }

    private fun markAcceptedLocked(seq: Long) {
        if (seq > maxAcceptedSeq) {
            val shift = seq - maxAcceptedSeq
            windowBitmap = if (shift >= REPLAY_WINDOW_SIZE) 1L else (windowBitmap shl shift.toInt()) or 1L
            maxAcceptedSeq = seq
        } else {
            val diff = maxAcceptedSeq - seq
            if (diff < REPLAY_WINDOW_SIZE) {
                windowBitmap = windowBitmap or (1L shl diff.toInt())
            }
        }
    }

    private fun buildNonce(prefix: ByteArray, seq: Long): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(prefix)
            .putLong(seq)
            .array()

    private fun protocolError(detail: String): Result<ByteArray> =
        Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation(detail)))

    companion object {
        fun forClientInput(keys: DirectionalSessionKeys) =
            DatagramFrameCipher(keys.c2hKey, keys.h2cKey, PREFIX_INPUT_C2H, PREFIX_INPUT_H2C)

        fun forHostInput(keys: DirectionalSessionKeys) =
            DatagramFrameCipher(keys.h2cKey, keys.c2hKey, PREFIX_INPUT_H2C, PREFIX_INPUT_C2H)

        fun forClientMedia(keys: DirectionalSessionKeys) =
            DatagramFrameCipher(keys.c2hKey, keys.h2cKey, PREFIX_MEDIA_C2H, PREFIX_MEDIA_H2C)

        fun forHostMedia(keys: DirectionalSessionKeys) =
            DatagramFrameCipher(keys.h2cKey, keys.c2hKey, PREFIX_MEDIA_H2C, PREFIX_MEDIA_C2H)

        private fun validateKey(bytes: ByteArray): ByteArray {
            require(bytes.size == AES_KEY_SIZE_BYTES) { "Expected $AES_KEY_SIZE_BYTES-byte AES key" }
            return bytes
        }
    }
}
