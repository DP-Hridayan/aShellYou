package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val COOKIE_BYTES = 8
private const val SEQ_BYTES = 8
private const val TAG_BYTES = 16
private const val TAG_OFFSET = COOKIE_BYTES + SEQ_BYTES
private const val HEADER_BYTES = TAG_OFFSET + TAG_BYTES
private const val REPLAY_WINDOW_SIZE = 64
private const val BYTE_MASK = 0xFFL
private const val BITS_PER_BYTE = 8

/**
 * Outer UDP packet authentication layer applied outside KCP ARQ buffers:
 * `[8B sessionCookie][8B packetSeq BE][16B truncated HMAC-SHA256][kcpSegment]`.
 *
 * Drops spoofed, unauthenticated, corrupted, or replayed UDP packets before they reach KCP.
 */
class PreKcpPacketAuthenticator(
    private val keyBytes: ByteArray,
    private val sessionCookie: ByteArray
) {
    private val validatedCookie = sessionCookie.copyOf().also {
        require(it.size == COOKIE_BYTES) { "Session cookie must be $COOKIE_BYTES bytes" }
    }
    private val txLock = Any()
    private val rxLock = Any()
    private val txScratch = HmacScratch(keyBytes)
    private val rxScratch = HmacScratch(keyBytes)
    private var txSeq = 0L
    private var maxAcceptedSeq = 0L
    private var windowBitmap = 0L

    fun seal(payload: ByteArray): ByteArray = synchronized(txLock) {
        val seq = ++txSeq
        computeTagWith(txScratch, seq, payload, 0, payload.size)
        ByteBuffer.allocate(HEADER_BYTES + payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(validatedCookie)
            .putLong(seq)
            .put(txScratch.macScratch, 0, TAG_BYTES)
            .put(payload)
            .array()
    }

    fun open(datagram: ByteArray, length: Int = datagram.size): Result<ByteArray> {
        if (length < HEADER_BYTES || length > datagram.size) {
            return protocolError("Datagram too short")
        }
        if (!constantTimeEquals(datagram, 0, validatedCookie, COOKIE_BYTES)) {
            return protocolError("Session cookie mismatch")
        }
        val seq = ByteBuffer.wrap(datagram, COOKIE_BYTES, SEQ_BYTES).order(ByteOrder.BIG_ENDIAN).long
        val payloadLen = length - HEADER_BYTES
        return synchronized(rxLock) {
            computeTagWith(rxScratch, seq, datagram, HEADER_BYTES, payloadLen)
            if (!constantTimeEquals(datagram, TAG_OFFSET, rxScratch.macScratch, TAG_BYTES)) {
                protocolError("Pre-KCP HMAC invalid")
            } else if (!acceptSequenceLocked(seq)) {
                protocolError("Replayed or stale UDP sequence")
            } else {
                Result.success(datagram.copyOfRange(HEADER_BYTES, length))
            }
        }
    }

    internal fun keyCopyForTest(): ByteArray = keyBytes.copyOf()

    internal fun cookieCopyForTest(): ByteArray = validatedCookie.copyOf()

    private fun acceptSequenceLocked(seq: Long): Boolean {
        if (seq <= 0L) return false
        if (seq > maxAcceptedSeq) {
            val shift = seq - maxAcceptedSeq
            windowBitmap = if (shift >= REPLAY_WINDOW_SIZE) 1L else (windowBitmap shl shift.toInt()) or 1L
            maxAcceptedSeq = seq
            return true
        }
        val diff = maxAcceptedSeq - seq
        if (diff >= REPLAY_WINDOW_SIZE) return false
        val mask = 1L shl diff.toInt()
        if ((windowBitmap and mask) != 0L) return false
        windowBitmap = windowBitmap or mask
        return true
    }

    private fun computeTagWith(
        scratch: HmacScratch,
        seq: Long,
        payload: ByteArray,
        payloadOffset: Int,
        payloadLength: Int
    ) {
        var value = seq
        for (index in SEQ_BYTES - 1 downTo 0) {
            scratch.seqScratch[index] = (value and BYTE_MASK).toByte()
            value = value ushr BITS_PER_BYTE
        }
        scratch.hmac.update(validatedCookie, 0, COOKIE_BYTES)
        scratch.hmac.update(scratch.seqScratch, 0, SEQ_BYTES)
        scratch.hmac.update(payload, payloadOffset, payloadLength)
        scratch.hmac.doFinal(scratch.macScratch, 0)
    }

    private fun constantTimeEquals(
        actual: ByteArray,
        actualOffset: Int,
        expected: ByteArray,
        length: Int
    ): Boolean {
        var diff = 0
        for (index in 0 until length) {
            diff = diff or (actual[actualOffset + index].toInt() xor expected[index].toInt())
        }
        return diff == 0
    }

    private fun protocolError(detail: String): Result<ByteArray> =
        Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation(detail)))
}

private class HmacScratch(keyBytes: ByteArray) {
    val hmac = HMac(SHA256Digest()).apply { init(KeyParameter(keyBytes)) }
    val seqScratch = ByteArray(SEQ_BYTES)
    val macScratch = ByteArray(hmac.macSize)
}
