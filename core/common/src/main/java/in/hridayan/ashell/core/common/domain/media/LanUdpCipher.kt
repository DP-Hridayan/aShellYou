package `in`.hridayan.ashell.core.common.domain.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

const val LAN_UDP_KIND_INPUT: Byte = 12
const val LAN_UDP_KIND_PING: Byte = 10
const val LAN_UDP_KIND_PONG: Byte = 11

private const val LAN_UDP_SEQ_BYTES = 8
private const val LAN_UDP_TAG_BYTES = 8
const val LAN_UDP_HEADER_BYTES = LAN_UDP_SEQ_BYTES + LAN_UDP_TAG_BYTES
private const val REPLAY_WINDOW_SIZE = 64

/**
 * Authenticated & anti-replay framing (`[seq:8B][hmac8:8B][payload]`) using HMAC-SHA256 keyed with
 * `SHA-256(tokenHex)` so Wi-Fi LAN UDP scrcpy frames cannot be injected or replayed on shared networks.
 */
class LanUdpCipher(tokenHex: String) {
    private val secretKey: SecretKeySpec
    private val txSeq = AtomicLong(0L)
    private val rxWindow = ReplayWindow64()
    private val txLock = Any()
    private val rxLock = Any()
    private val txMac: Mac
    private val rxMac: Mac

    init {
        val keyDigest = MessageDigest.getInstance("SHA-256")
            .digest(tokenHex.toByteArray(Charsets.US_ASCII))
        secretKey = SecretKeySpec(keyDigest, "HmacSHA256")
        txMac = Mac.getInstance("HmacSHA256").apply { init(secretKey) }
        rxMac = Mac.getInstance("HmacSHA256").apply { init(secretKey) }
    }

    fun seal(payload: ByteArray): ByteArray {
        val seq = txSeq.incrementAndGet()
        val seqBytes = longToBytes(seq)
        val tag = synchronized(txLock) {
            txMac.reset()
            txMac.update(seqBytes)
            txMac.update(payload)
            txMac.doFinal().copyOf(LAN_UDP_TAG_BYTES)
        }
        return ByteBuffer.allocate(LAN_UDP_HEADER_BYTES + payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(seqBytes)
            .put(tag)
            .put(payload)
            .array()
    }

    fun open(datagram: ByteArray, length: Int = datagram.size): ByteArray? {
        if (length < LAN_UDP_HEADER_BYTES || length > datagram.size) return null
        val seq = ByteBuffer.wrap(datagram, 0, LAN_UDP_SEQ_BYTES).order(ByteOrder.BIG_ENDIAN).long
        if (seq <= 0L) return null
        val receivedTag = datagram.copyOfRange(LAN_UDP_SEQ_BYTES, LAN_UDP_HEADER_BYTES)
        val seqBytes = datagram.copyOfRange(0, LAN_UDP_SEQ_BYTES)
        val bodyLen = length - LAN_UDP_HEADER_BYTES
        val expectedTag = synchronized(rxLock) {
            if (!rxWindow.canAccept(seq)) return@synchronized null
            rxMac.reset()
            rxMac.update(seqBytes)
            rxMac.update(datagram, LAN_UDP_HEADER_BYTES, bodyLen)
            rxMac.doFinal().copyOf(LAN_UDP_TAG_BYTES)
        } ?: return null
        if (!MessageDigest.isEqual(receivedTag, expectedTag)) return null
        synchronized(rxLock) {
            if (!rxWindow.markAccepted(seq)) return null
        }
        return datagram.copyOfRange(LAN_UDP_HEADER_BYTES, length)
    }

    private fun longToBytes(v: Long): ByteArray =
        ByteBuffer.allocate(LAN_UDP_SEQ_BYTES).order(ByteOrder.BIG_ENDIAN).putLong(v).array()
}

private class ReplayWindow64 {
    private var maxSeq: Long = 0L
    private var bitmap: Long = 0L

    fun canAccept(seq: Long): Boolean {
        if (seq <= 0L) return false
        if (seq > maxSeq) return true
        val diff = maxSeq - seq
        if (diff >= REPLAY_WINDOW_SIZE) return false
        return (bitmap and (1L shl diff.toInt())) == 0L
    }

    fun markAccepted(seq: Long): Boolean {
        if (!canAccept(seq)) return false
        if (seq > maxSeq) {
            val shift = seq - maxSeq
            bitmap = if (shift >= REPLAY_WINDOW_SIZE) 1L else ((bitmap shl shift.toInt()) or 1L)
            maxSeq = seq
        } else {
            val diff = (maxSeq - seq).toInt()
            bitmap = bitmap or (1L shl diff)
        }
        return true
    }
}
