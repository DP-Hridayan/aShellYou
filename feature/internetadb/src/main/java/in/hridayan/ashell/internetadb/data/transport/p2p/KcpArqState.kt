package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TreeMap

internal const val ARQ_HEADER_BYTES = 9
internal const val SEG_TYPE_DATA: Byte = 0x01
internal const val SEG_TYPE_ACK: Byte = 0x02
internal const val SEG_TYPE_PUNCH: Byte = 0x03
internal const val SEG_TYPE_CLOSE: Byte = 0x04
internal const val INITIAL_RTO_MS = 160L
internal const val MIN_RTO_MS = 85L
internal const val MAX_RTO_MS = 1000L
internal const val MAX_IN_FLIGHT_WINDOW = 256
internal const val FRAME_LEN_BYTES = 4
private const val FAST_ACK_THRESHOLD = 3
private const val RTT_VAR_FACTOR = 4L
private const val SRTT_PREV_WEIGHT = 7L
private const val SRTT_DENOMINATOR = 8L
private const val RTTVAR_PREV_WEIGHT = 3L
private const val RTTVAR_DENOMINATOR = 4L
private const val RX_INITIAL_CAPACITY = 16 * 1024
private const val CIPHER_ENVELOPE_OVERHEAD = 64
internal const val MAX_ENVELOPE_BYTES = InternetAdbConst.MAX_FRAME_PAYLOAD_BYTES + CIPHER_ENVELOPE_OVERHEAD

internal data class InFlightSegment(
    val seq: Int,
    val wireSegment: ByteArray,
    var lastSentAtMs: Long,
    var rtoMs: Long,
    var fastAckCount: Int = 0,
    var maxAckedAtFastRetransmit: Int = 0,
    var retransmitted: Boolean = false
)

internal data class ArqProcessOutcome(
    val ackWire: ByteArray?,
    val completedFrames: List<ByteArray>,
    val fastRetransmitWire: ByteArray? = null
)

internal class KcpArqState {
    private val lock = Any()
    private var nextTxSeq = 1
    private var nextExpectedRxSeq = 1
    private val unackedTx = TreeMap<Int, InFlightSegment>()
    private val outOfOrderRx = TreeMap<Int, ByteArray>()
    private val rxAccumulator = RxFrameBuffer()
    private var srttMs: Long = 0L
    private var rttVarMs: Long = 0L
    private var hasRttSample: Boolean = false

    fun hasOutOfOrderGap(): Boolean = synchronized(lock) { outOfOrderRx.isNotEmpty() }

    fun windowSize(): Int = synchronized(lock) { unackedTx.size }

    fun currentRtoMs(): Long = synchronized(lock) { currentRtoLocked() }

    fun enqueueDataChunk(chunk: ByteArray, nowMs: Long): InFlightSegment = synchronized(lock) {
        val seq = nextTxSeq++
        val wire = buildDataSegment(seq, nextExpectedRxSeq, chunk)
        InFlightSegment(seq, wire, nowMs, currentRtoLocked()).also { unackedTx[seq] = it }
    }

    fun dueRetransmissions(nowMs: Long): List<ByteArray> = synchronized(lock) {
        unackedTx.values.filter { nowMs - it.lastSentAtMs >= it.rtoMs }.onEach { seg ->
            seg.lastSentAtMs = nowMs
            seg.rtoMs = minOf(seg.rtoMs * 2, MAX_RTO_MS)
            seg.retransmitted = true
        }.map { it.wireSegment }
    }

    fun processSegment(
        type: Byte,
        seq: Int,
        peerAck: Int,
        buf: ByteBuffer,
        nowMs: Long = System.currentTimeMillis()
    ): ArqProcessOutcome = synchronized(lock) {
        if (type == SEG_TYPE_ACK) {
            unackedTx[seq]?.let { recordRttSampleLocked(it, nowMs) }
        }
        acknowledgeUpToLocked(peerAck)
        when (type) {
            SEG_TYPE_ACK -> {
                unackedTx.remove(seq)
                ArqProcessOutcome(
                    ackWire = null,
                    completedFrames = emptyList(),
                    fastRetransmitWire = checkFastRetransmitLocked(seq, peerAck, nowMs)
                )
            }

            SEG_TYPE_DATA -> {
                val payload = ByteArray(buf.remaining()).also { buf.get(it) }
                if (seq >= nextExpectedRxSeq) outOfOrderRx.putIfAbsent(seq, payload)
                val frames = drainInOrderLocked()
                ArqProcessOutcome(
                    ackWire = buildControlSegment(SEG_TYPE_ACK, seq, nextExpectedRxSeq),
                    completedFrames = frames
                )
            }

            else -> ArqProcessOutcome(ackWire = null, completedFrames = emptyList())
        }
    }

    private fun checkFastRetransmitLocked(ackedSeq: Int, peerAck: Int, nowMs: Long): ByteArray? {
        val head = unackedTx.firstEntry()?.value ?: return null
        val eligible = head.seq == peerAck &&
            ackedSeq > head.seq &&
            ackedSeq > head.maxAckedAtFastRetransmit
        if (!eligible) return null
        head.fastAckCount++
        if (head.fastAckCount < FAST_ACK_THRESHOLD) return null
        head.fastAckCount = 0
        head.lastSentAtMs = nowMs
        head.retransmitted = true
        head.maxAckedAtFastRetransmit = nextTxSeq - 1
        return head.wireSegment
    }

    private fun currentRtoLocked(): Long {
        if (!hasRttSample) return INITIAL_RTO_MS
        val computed = srttMs + maxOf(1L, RTT_VAR_FACTOR * rttVarMs)
        return computed.coerceIn(MIN_RTO_MS, MAX_RTO_MS)
    }

    private fun recordRttSampleLocked(seg: InFlightSegment, nowMs: Long) {
        if (seg.retransmitted || nowMs < seg.lastSentAtMs) return
        val sample = nowMs - seg.lastSentAtMs
        if (!hasRttSample) {
            srttMs = sample
            rttVarMs = sample / 2
            hasRttSample = true
        } else {
            val delta = if (sample >= srttMs) sample - srttMs else srttMs - sample
            rttVarMs = (RTTVAR_PREV_WEIGHT * rttVarMs + delta) / RTTVAR_DENOMINATOR
            srttMs = (SRTT_PREV_WEIGHT * srttMs + sample) / SRTT_DENOMINATOR
        }
    }

    fun buildControlSegment(type: Byte, seq: Int, ack: Int = 0): ByteArray =
        ByteBuffer.allocate(ARQ_HEADER_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(type)
            .putInt(seq)
            .putInt(ack)
            .array()

    private fun buildDataSegment(seq: Int, ack: Int, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(ARQ_HEADER_BYTES + payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(SEG_TYPE_DATA)
            .putInt(seq)
            .putInt(ack)
            .put(payload)
            .array()

    private fun acknowledgeUpToLocked(cumAck: Int) {
        val iterator = unackedTx.keys.iterator()
        while (iterator.hasNext()) {
            val pendingSeq = iterator.next()
            if (pendingSeq < cumAck) iterator.remove() else break
        }
    }

    private fun drainInOrderLocked(): List<ByteArray> {
        while (true) {
            val chunk = outOfOrderRx.remove(nextExpectedRxSeq) ?: break
            rxAccumulator.append(chunk)
            nextExpectedRxSeq++
        }
        return rxAccumulator.drainFrames()
    }
}

internal class CoalescedAckTracker(private val intervalSegments: Int) {
    private val lock = Any()
    private var pendingAckWire: ByteArray? = null
    private var count = 0

    fun recordAndMaybeEmit(ackWire: ByteArray, hasOutOfOrderGap: Boolean): ByteArray? = synchronized(lock) {
        if (hasOutOfOrderGap || ++count >= intervalSegments) {
            pendingAckWire = null
            count = 0
            ackWire
        } else {
            pendingAckWire = ackWire
            null
        }
    }

    fun takePending(): ByteArray? = synchronized(lock) {
        pendingAckWire.also {
            pendingAckWire = null
            count = 0
        }
    }
}

private class RxFrameBuffer {
    private var data = ByteArray(RX_INITIAL_CAPACITY)
    private var head = 0
    private var tail = 0

    fun append(chunk: ByteArray) {
        ensureCapacity(chunk.size)
        System.arraycopy(chunk, 0, data, tail, chunk.size)
        tail += chunk.size
    }

    fun drainFrames(): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        while (tail - head >= FRAME_LEN_BYTES) {
            val frameLen = ByteBuffer.wrap(data, head, FRAME_LEN_BYTES)
                .order(ByteOrder.BIG_ENDIAN)
                .int
            if (frameLen < 0 || frameLen > MAX_ENVELOPE_BYTES) {
                head = 0
                tail = 0
                return frames
            }
            val totalNeeded = FRAME_LEN_BYTES + frameLen
            if (tail - head < totalNeeded) break
            frames.add(data.copyOfRange(head + FRAME_LEN_BYTES, head + totalNeeded))
            head += totalNeeded
        }
        compactIfNeeded()
        return frames
    }

    private fun ensureCapacity(extra: Int) {
        val unread = tail - head
        if (unread + extra > data.size) {
            val grown = ByteArray(maxOf(data.size * 2, unread + extra))
            if (unread > 0) System.arraycopy(data, head, grown, 0, unread)
            data = grown
            head = 0
            tail = unread
        } else if (data.size - tail < extra) {
            compactNow()
        }
    }

    private fun compactIfNeeded() {
        if (head == tail) {
            head = 0
            tail = 0
        } else if (head >= data.size / 2) {
            compactNow()
        }
    }

    private fun compactNow() {
        val unread = tail - head
        if (unread > 0) System.arraycopy(data, head, data, 0, unread)
        head = 0
        tail = unread
    }
}
