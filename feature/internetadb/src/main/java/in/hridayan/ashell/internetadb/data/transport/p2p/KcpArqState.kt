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
internal const val SEG_TYPE_INPUT_DGRAM: Byte = 0x05
internal const val SEG_TYPE_MEDIA_DGRAM: Byte = 0x06
internal const val INITIAL_RTO_MS = 350L
internal const val MIN_RTO_MS = 60L
internal const val MAX_RTO_MS = 900L
internal const val MAX_IN_FLIGHT_WINDOW = 112
internal const val INITIAL_CWND_SEGMENTS = 16
internal const val MIN_CWND_SEGMENTS = 4
internal const val FRAME_LEN_BYTES = 4
private const val SLOW_START_CWND_THRESHOLD = 48
private const val FAST_RETRANSMIT_MAX_SCAN = 16
private const val FAST_RETRANSMIT_MAX_BURST = 4
private const val CWND_REDUCTION_NUMERATOR = 3
private const val CWND_REDUCTION_DENOMINATOR = 4
private const val BASE_RTT_WINDOW_MS = 15_000L
private const val TARGET_QUEUING_DELAY_MS = 75L
private const val SEVERE_QUEUING_DELAY_MS = 140L
private const val DELAY_STREAK_REQUIRED = 2
private const val MIN_ACK_COALESCE_SLACK_MS = 25L
private const val FAST_ACK_THRESHOLD = 3
private const val RTT_VAR_FACTOR = 2L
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
    val fastRetransmits: List<ByteArray> = emptyList()
) {
    val fastRetransmitWire: ByteArray?
        get() = fastRetransmits.firstOrNull()
}

private const val MIN_BWE_RTT_MS = 15L
private const val BWE_CHUNK_BYTES = 1120L
private const val BITS_PER_BYTE_LONG = 8_000L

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
    private val cwndState = KcpCwndState()

    fun hasOutOfOrderGap(): Boolean = synchronized(lock) { outOfOrderRx.isNotEmpty() }

    fun windowSize(): Int = synchronized(lock) { unackedTx.size }

    fun congestionWindow(): Int = synchronized(lock) { cwndState.cwnd }

    fun currentRtoMs(): Long = synchronized(lock) { currentRtoLocked() }

    val estimatedBweBps: Int
        get() = synchronized(lock) {
            if (!hasRttSample) return@synchronized 0
            val effectiveRtt = maxOf(MIN_BWE_RTT_MS, srttMs)
            val raw = (cwndState.cwnd.toLong() * BWE_CHUNK_BYTES * BITS_PER_BYTE_LONG) / effectiveRtt
            raw.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }

    fun enqueueDataChunk(chunk: ByteArray, nowMs: Long): InFlightSegment = synchronized(lock) {
        val seq = nextTxSeq++
        val wire = buildKcpSegment(SEG_TYPE_DATA, seq, nextExpectedRxSeq, chunk)
        InFlightSegment(seq, wire, nowMs, currentRtoLocked()).also { unackedTx[seq] = it }
    }

    fun dueRetransmissions(nowMs: Long, maxCount: Int = Int.MAX_VALUE): List<ByteArray> = synchronized(lock) {
        val due = unackedTx.values
            .asSequence()
            .filter { nowMs - it.lastSentAtMs >= it.rtoMs }
            .take(maxCount)
            .onEach { seg ->
                seg.lastSentAtMs = nowMs
                seg.rtoMs = minOf(MAX_RTO_MS, seg.rtoMs + seg.rtoMs / 2)
                seg.retransmitted = true
            }
            .map { it.wireSegment }
            .toList()
        if (due.isNotEmpty()) cwndState.onLossDetected(nowMs, srttMs)
        due
    }

    fun processSegment(
        type: Byte,
        seq: Int,
        peerAck: Int,
        buf: ByteBuffer,
        nowMs: Long = System.currentTimeMillis()
    ): ArqProcessOutcome = synchronized(lock) {
        if (type == SEG_TYPE_ACK) {
            return@synchronized handleAckSegmentLocked(seq, peerAck, nowMs)
        }
        acknowledgeUpToLocked(peerAck)
        if (type == SEG_TYPE_DATA) {
            val payload = ByteArray(buf.remaining()).also { buf.get(it) }
            if (seq >= nextExpectedRxSeq) outOfOrderRx.putIfAbsent(seq, payload)
            val frames = drainInOrderLocked()
            return@synchronized ArqProcessOutcome(
                ackWire = buildControlSegment(SEG_TYPE_ACK, seq, nextExpectedRxSeq),
                completedFrames = frames
            )
        }
        ArqProcessOutcome(ackWire = null, completedFrames = emptyList())
    }

    private fun handleAckSegmentLocked(seq: Int, peerAck: Int, nowMs: Long): ArqProcessOutcome {
        val rttAcked = unackedTx[seq]?.also { recordRttSampleLocked(it, nowMs) } != null
        val cumAcked = acknowledgeUpToLocked(peerAck)
        val removed = unackedTx.remove(seq) != null
        val retransmits = checkFastRetransmitLocked(seq, nowMs)
        if (retransmits.isNotEmpty()) {
            cwndState.onLossDetected(nowMs, srttMs)
        } else if (rttAcked || removed || cumAcked) {
            cwndState.onCleanAck(nowMs, currentRtoLocked())
        }
        return ArqProcessOutcome(ackWire = null, completedFrames = emptyList(), fastRetransmits = retransmits)
    }

    private fun checkFastRetransmitLocked(ackedSeq: Int, nowMs: Long): List<ByteArray> {
        val retransmits = mutableListOf<ByteArray>()
        unackedTx.values.asSequence()
            .takeWhile { it.seq < ackedSeq }
            .take(FAST_RETRANSMIT_MAX_SCAN)
            .filter { ackedSeq > it.maxAckedAtFastRetransmit }
            .forEach { seg ->
                seg.fastAckCount++
                if (seg.fastAckCount >= FAST_ACK_THRESHOLD && retransmits.size < FAST_RETRANSMIT_MAX_BURST) {
                    seg.fastAckCount = 0
                    seg.lastSentAtMs = nowMs
                    seg.retransmitted = true
                    seg.maxAckedAtFastRetransmit = nextTxSeq - 1
                    retransmits.add(seg.wireSegment)
                }
            }
        return retransmits
    }

    private fun currentRtoLocked(): Long {
        if (!hasRttSample) return INITIAL_RTO_MS
        val computed = srttMs + maxOf(MIN_ACK_COALESCE_SLACK_MS, RTT_VAR_FACTOR * rttVarMs)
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
        cwndState.onRttSample(sample, nowMs, currentRtoLocked())
    }

    fun buildControlSegment(type: Byte, seq: Int, ack: Int = 0): ByteArray =
        buildKcpSegment(type, seq, ack, null)

    private fun acknowledgeUpToLocked(cumAck: Int): Boolean {
        var removed = false
        val iterator = unackedTx.keys.iterator()
        while (iterator.hasNext()) {
            val pendingSeq = iterator.next()
            if (pendingSeq < cumAck) {
                iterator.remove()
                removed = true
            } else {
                break
            }
        }
        return removed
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

internal class KcpCwndState {
    var cwnd: Int = INITIAL_CWND_SEGMENTS
        private set
    private var ackCredit: Int = 0
    private var lastReductionAtMs: Long = 0L
    private var baseRttMs: Long = 0L
    private var baseRttUpdatedAtMs: Long = 0L
    private var delayStreak: Int = 0
    private var lastDelayHigh: Boolean = false

    fun onRttSample(rttMs: Long, nowMs: Long, rtoMs: Long) {
        val expired = nowMs - baseRttUpdatedAtMs >= BASE_RTT_WINDOW_MS
        if (baseRttMs == 0L || rttMs < baseRttMs || expired) {
            baseRttMs = rttMs
            baseRttUpdatedAtMs = nowMs
        }
        val queueDelay = rttMs - baseRttMs
        lastDelayHigh = queueDelay > TARGET_QUEUING_DELAY_MS
        if (!lastDelayHigh) {
            delayStreak = 0
            return
        }
        delayStreak++
        if (queueDelay >= SEVERE_QUEUING_DELAY_MS || delayStreak >= DELAY_STREAK_REQUIRED) {
            reduceCwnd(nowMs, rtoMs)
        }
    }

    fun onCleanAck(nowMs: Long, rtoMs: Long) {
        if (lastDelayHigh || nowMs - lastReductionAtMs < rtoMs || cwnd >= MAX_IN_FLIGHT_WINDOW) return
        ackCredit++
        val targetAcks = if (cwnd < SLOW_START_CWND_THRESHOLD) 2 else cwnd
        if (ackCredit >= targetAcks) {
            ackCredit = 0
            cwnd = minOf(MAX_IN_FLIGHT_WINDOW, cwnd + 1)
        }
    }

    fun onLossDetected(nowMs: Long, srttMs: Long) {
        reduceCwnd(nowMs, srttMs)
    }

    private fun reduceCwnd(nowMs: Long, windowMs: Long) {
        val cooldownMs = maxOf(windowMs, MIN_RTO_MS)
        if (nowMs - lastReductionAtMs < cooldownMs) return
        lastReductionAtMs = nowMs
        delayStreak = 0
        ackCredit = 0
        cwnd = maxOf(MIN_CWND_SEGMENTS, cwnd * CWND_REDUCTION_NUMERATOR / CWND_REDUCTION_DENOMINATOR)
    }
}

private fun buildKcpSegment(type: Byte, seq: Int, ack: Int, payload: ByteArray?): ByteArray =
    ByteBuffer.allocate(ARQ_HEADER_BYTES + (payload?.size ?: 0))
        .order(ByteOrder.BIG_ENDIAN)
        .put(type)
        .putInt(seq)
        .putInt(ack)
        .apply { if (payload != null) put(payload) }
        .array()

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
