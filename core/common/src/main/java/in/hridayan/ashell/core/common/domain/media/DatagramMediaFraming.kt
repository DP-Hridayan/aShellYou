package `in`.hridayan.ashell.core.common.domain.media

import java.nio.ByteBuffer
import java.nio.ByteOrder

const val MAX_SINGLE_INPUT_DGRAM_PAYLOAD = 1150
const val MAX_INPUT_DGRAM_WIRE_BYTES = 1200
const val MAX_MEDIA_SLICE_BYTES = 1040
const val INPUT_REDUNDANCY_WINDOW = 3
const val MEDIA_SLICE_HEADER_BYTES = 22
const val MEDIA_NACK_BYTES = 17
const val MEDIA_PLI_BYTES = 13
const val MEDIA_FEC_HEADER_BYTES = 18
const val MEDIA_TELEMETRY_BYTES = 13
const val MEDIA_FEEDBACK_BYTES = 25
const val MAX_FEC_SLICE_COUNT = 64
const val DUAL_PARITY_MIN_SLICES = 4
const val PARITY_GROUP_ALL = 0
const val PARITY_GROUP_EVEN = 1
const val PARITY_GROUP_ODD = 2

private const val SHORT_MASK = 0xFFFF
private const val KIND_MEDIA_SLICE: Byte = 1
private const val KIND_MEDIA_NACK: Byte = 2
private const val KIND_MEDIA_PLI: Byte = 3
private const val KIND_MEDIA_FEC: Byte = 4
private const val KIND_MEDIA_TELEMETRY: Byte = 5
private const val KIND_MEDIA_FEEDBACK: Byte = 6
private const val FLAG_KEY_FRAME = 1
private const val FLAG_PARITY_EVEN = 2
private const val FLAG_PARITY_ODD = 4

data class InputBatchEntry(val seq: Int, val bytes: ByteArray)

sealed interface MediaDatagramMessage {
    data class Slice(
        val streamId: Int,
        val epoch: Int,
        val isKeyFrame: Boolean,
        val frameSeq: Int,
        val fragIdx: Int,
        val fragTotal: Int,
        val payload: ByteArray,
        val sentAtMs: Int = 0
    ) : MediaDatagramMessage

    data class Nack(
        val streamId: Int,
        val epoch: Int,
        val frameSeq: Int,
        val missingMask: Int
    ) : MediaDatagramMessage

    data class Pli(
        val streamId: Int,
        val epoch: Int,
        val lastGoodSeq: Int
    ) : MediaDatagramMessage

    data class FecParity(
        val streamId: Int,
        val epoch: Int,
        val isKeyFrame: Boolean,
        val frameSeq: Int,
        val fragTotal: Int,
        val lengthXor: Int,
        val parityPayload: ByteArray,
        val parityGroup: Int = PARITY_GROUP_ALL
    ) : MediaDatagramMessage

    data class HostTelemetry(
        val streamId: Int,
        val shedFrames: Int,
        val targetBps: Int
    ) : MediaDatagramMessage

    /** 100 ms receiver delay-gradient and loss report driving real host pacing/CBR adaptation. */
    data class MediaFeedback(
        val streamId: Int,
        val epoch: Int,
        val receivedBps: Int,
        val queueDelayDeltaMs: Int,
        val lossPerMille: Int,
        val expiredFrames: Int
    ) : MediaDatagramMessage
}

/**
 * Encodes a rolling redundancy window of recent input batches (`[streamId][seq][count][entries...]`)
 * so any dropped UDP input datagram heals automatically with zero stalls while stream switches
 * isolate old datagrams cleanly from new sequence counters.
 */
object InputDatagramCodec {
    private const val HEADER_BYTES = 9
    private const val ENTRY_LEN_BYTES = 6

    fun encodeWindow(entries: List<InputBatchEntry>, streamId: Int = 0): ByteArray {
        val totalPayload = entries.sumOf { ENTRY_LEN_BYTES + it.bytes.size }
        val buf = ByteBuffer.allocate(HEADER_BYTES + totalPayload).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(streamId)
        buf.putInt(entries.lastOrNull()?.seq ?: 0)
        buf.put(entries.size.toByte())
        for (entry in entries) {
            buf.putInt(entry.seq)
            buf.putShort(entry.bytes.size.toShort())
            buf.put(entry.bytes)
        }
        return buf.array()
    }

    fun encodeWindowBounded(
        recentWindow: ArrayDeque<InputBatchEntry>,
        streamId: Int,
        maxWireBytes: Int = MAX_INPUT_DGRAM_WIRE_BYTES
    ): ByteArray? {
        while (recentWindow.isNotEmpty()) {
            val encoded = encodeWindow(recentWindow.toList(), streamId)
            if (encoded.size <= maxWireBytes) return encoded
            if (recentWindow.size == 1) return null
            recentWindow.removeFirst()
        }
        return null
    }

    fun decodeWindow(wire: ByteArray): List<InputBatchEntry> = decodeWindowWithStream(wire).second

    fun decodeWindowWithStream(wire: ByteArray): Pair<Int, List<InputBatchEntry>> {
        if (wire.size < HEADER_BYTES) return 0 to emptyList()
        val buf = ByteBuffer.wrap(wire).order(ByteOrder.BIG_ENDIAN)
        val streamId = buf.int
        buf.int // highest seq
        val count = buf.get().toInt() and 0xFF
        val out = ArrayList<InputBatchEntry>(count)
        repeat(count) {
            if (buf.remaining() < ENTRY_LEN_BYTES) return streamId to out
            val seq = buf.int
            val len = buf.short.toInt() and SHORT_MASK
            if (len < 0 || buf.remaining() < len) return streamId to out
            val payload = ByteArray(len).also { buf.get(it) }
            out += InputBatchEntry(seq, payload)
        }
        return streamId to out
    }
}

/** Deduplicates redundant input batches while resetting cleanly across direct control streams. */
class InputDatagramDeduplicator {
    private var activeStreamId = 0
    private var lastAppliedSeq = 0

    @Synchronized
    fun activateStream(streamId: Int) {
        if (streamId != activeStreamId) {
            activeStreamId = streamId
            lastAppliedSeq = 0
        }
    }

    @Synchronized
    fun collectUnseen(entries: List<InputBatchEntry>): List<ByteArray> =
        collectUnseen(streamId = activeStreamId, entries = entries)

    @Synchronized
    fun collectUnseen(streamId: Int, entries: List<InputBatchEntry>): List<ByteArray> {
        if (activeStreamId != 0 && streamId != activeStreamId) return emptyList()
        val result = mutableListOf<ByteArray>()
        for (entry in entries) {
            if (entry.seq > lastAppliedSeq) {
                lastAppliedSeq = entry.seq
                result += entry.bytes
            }
        }
        return result
    }
}

object MediaSliceCodec {

    fun encodeSlice(slice: MediaDatagramMessage.Slice): ByteArray {
        val flags = if (slice.isKeyFrame) FLAG_KEY_FRAME else 0
        return ByteBuffer.allocate(MEDIA_SLICE_HEADER_BYTES + slice.payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_SLICE)
            .putInt(slice.streamId)
            .putInt(slice.epoch)
            .put(flags.toByte())
            .putInt(slice.frameSeq)
            .putShort(slice.fragIdx.toShort())
            .putShort(slice.fragTotal.toShort())
            .putInt(slice.sentAtMs)
            .put(slice.payload)
            .array()
    }

    fun encodeNack(nack: MediaDatagramMessage.Nack): ByteArray =
        ByteBuffer.allocate(MEDIA_NACK_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_NACK)
            .putInt(nack.streamId)
            .putInt(nack.epoch)
            .putInt(nack.frameSeq)
            .putInt(nack.missingMask)
            .array()

    fun encodePli(pli: MediaDatagramMessage.Pli): ByteArray =
        ByteBuffer.allocate(MEDIA_PLI_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_PLI)
            .putInt(pli.streamId)
            .putInt(pli.epoch)
            .putInt(pli.lastGoodSeq)
            .array()

    fun encodeFecParity(fec: MediaDatagramMessage.FecParity): ByteArray {
        val groupFlag = when (fec.parityGroup) {
            PARITY_GROUP_EVEN -> FLAG_PARITY_EVEN
            PARITY_GROUP_ODD -> FLAG_PARITY_ODD
            else -> 0
        }
        val flags = (if (fec.isKeyFrame) FLAG_KEY_FRAME else 0) or groupFlag
        return ByteBuffer.allocate(MEDIA_FEC_HEADER_BYTES + fec.parityPayload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_FEC)
            .putInt(fec.streamId)
            .putInt(fec.epoch)
            .put(flags.toByte())
            .putInt(fec.frameSeq)
            .putShort(fec.fragTotal.toShort())
            .putShort(fec.lengthXor.toShort())
            .put(fec.parityPayload)
            .array()
    }

    fun encodeHostTelemetry(telemetry: MediaDatagramMessage.HostTelemetry): ByteArray =
        ByteBuffer.allocate(MEDIA_TELEMETRY_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_TELEMETRY)
            .putInt(telemetry.streamId)
            .putInt(telemetry.shedFrames)
            .putInt(telemetry.targetBps)
            .array()

    fun encodeMediaFeedback(feedback: MediaDatagramMessage.MediaFeedback): ByteArray =
        ByteBuffer.allocate(MEDIA_FEEDBACK_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(KIND_MEDIA_FEEDBACK)
            .putInt(feedback.streamId)
            .putInt(feedback.epoch)
            .putInt(feedback.receivedBps)
            .putInt(feedback.queueDelayDeltaMs)
            .putInt(feedback.lossPerMille)
            .putInt(feedback.expiredFrames)
            .array()

    fun buildXorParityPacket(
        streamId: Int,
        epoch: Int,
        isKeyFrame: Boolean,
        frameSeq: Int,
        rawFrameBytes: ByteArray,
        maxSliceBytes: Int = MAX_MEDIA_SLICE_BYTES
    ): ByteArray? = buildParityForGroup(
        ParityFrameMeta(streamId, epoch, isKeyFrame, frameSeq),
        rawFrameBytes,
        maxSliceBytes,
        PARITY_GROUP_ALL
    )?.let(::encodeFecParity)

    /**
     * Emits single full-frame XOR parity for 2-3 slices or dual interleaved even/odd XOR parity
     * packets for 4+ slices so up to two adjacent lost UDP slices recover in 0 RTT.
     */
    fun buildXorParityPackets(
        streamId: Int,
        epoch: Int,
        isKeyFrame: Boolean,
        frameSeq: Int,
        rawFrameBytes: ByteArray,
        maxSliceBytes: Int = MAX_MEDIA_SLICE_BYTES
    ): List<ByteArray> {
        val total = maxOf(1, (rawFrameBytes.size + maxSliceBytes - 1) / maxSliceBytes)
        if (total !in 2..MAX_FEC_SLICE_COUNT) return emptyList()
        val meta = ParityFrameMeta(streamId, epoch, isKeyFrame, frameSeq)
        val groups = if (total < DUAL_PARITY_MIN_SLICES) {
            listOf(PARITY_GROUP_ALL)
        } else {
            listOf(PARITY_GROUP_EVEN, PARITY_GROUP_ODD)
        }
        return groups.mapNotNull { group ->
            buildParityForGroup(meta, rawFrameBytes, maxSliceBytes, group)?.let(::encodeFecParity)
        }
    }

    fun decode(bytes: ByteArray): MediaDatagramMessage? {
        if (bytes.isEmpty()) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        return when (buf.get()) {
            KIND_MEDIA_SLICE -> decodeSliceMessage(buf)
            KIND_MEDIA_NACK -> decodeNackMessage(buf)
            KIND_MEDIA_PLI -> decodePliMessage(buf)
            KIND_MEDIA_FEC -> decodeFecParityMessage(buf)
            KIND_MEDIA_TELEMETRY -> decodeTelemetryMessage(buf)
            KIND_MEDIA_FEEDBACK -> decodeMediaFeedbackMessage(buf)
            else -> null
        }
    }
}

private fun decodeSliceMessage(buf: ByteBuffer): MediaDatagramMessage.Slice? {
    if (buf.remaining() < MEDIA_SLICE_HEADER_BYTES - 1) return null
    val streamId = buf.int
    val epoch = buf.int
    val flags = buf.get().toInt()
    val frameSeq = buf.int
    val fragIdx = buf.short.toInt() and SHORT_MASK
    val fragTotal = buf.short.toInt() and SHORT_MASK
    val sentAtMs = buf.int
    val validRange = fragTotal > 0 && fragIdx in 0 until fragTotal
    if (!validRange) return null
    val payload = ByteArray(buf.remaining()).also { buf.get(it) }
    return MediaDatagramMessage.Slice(
        streamId = streamId,
        epoch = epoch,
        isKeyFrame = (flags and FLAG_KEY_FRAME) != 0,
        frameSeq = frameSeq,
        fragIdx = fragIdx,
        fragTotal = fragTotal,
        payload = payload,
        sentAtMs = sentAtMs
    )
}

private fun decodeNackMessage(buf: ByteBuffer): MediaDatagramMessage.Nack? {
    if (buf.remaining() < MEDIA_NACK_BYTES - 1) return null
    return MediaDatagramMessage.Nack(buf.int, buf.int, buf.int, buf.int)
}

private fun decodePliMessage(buf: ByteBuffer): MediaDatagramMessage.Pli? {
    if (buf.remaining() < MEDIA_PLI_BYTES - 1) return null
    return MediaDatagramMessage.Pli(buf.int, buf.int, buf.int)
}

private fun decodeFecParityMessage(buf: ByteBuffer): MediaDatagramMessage.FecParity? {
    if (buf.remaining() < MEDIA_FEC_HEADER_BYTES - 1) return null
    val streamId = buf.int
    val epoch = buf.int
    val flags = buf.get().toInt()
    val frameSeq = buf.int
    val fragTotal = buf.short.toInt() and SHORT_MASK
    val lengthXor = buf.short.toInt() and SHORT_MASK
    if (fragTotal !in 2..MAX_FEC_SLICE_COUNT) return null
    val parity = ByteArray(buf.remaining()).also { buf.get(it) }
    val group = when {
        (flags and FLAG_PARITY_EVEN) != 0 -> PARITY_GROUP_EVEN
        (flags and FLAG_PARITY_ODD) != 0 -> PARITY_GROUP_ODD
        else -> PARITY_GROUP_ALL
    }
    return MediaDatagramMessage.FecParity(
        streamId = streamId,
        epoch = epoch,
        isKeyFrame = (flags and FLAG_KEY_FRAME) != 0,
        frameSeq = frameSeq,
        fragTotal = fragTotal,
        lengthXor = lengthXor,
        parityPayload = parity,
        parityGroup = group
    )
}

private data class ParityFrameMeta(
    val streamId: Int,
    val epoch: Int,
    val isKeyFrame: Boolean,
    val frameSeq: Int
)

private fun buildParityForGroup(
    meta: ParityFrameMeta,
    rawFrameBytes: ByteArray,
    maxSliceBytes: Int,
    parityGroup: Int
): MediaDatagramMessage.FecParity? {
    val total = maxOf(1, (rawFrameBytes.size + maxSliceBytes - 1) / maxSliceBytes)
    if (total !in 2..MAX_FEC_SLICE_COUNT) return null
    val sliceLen = minOf(maxSliceBytes, rawFrameBytes.size)
    val parity = ByteArray(sliceLen)
    var lengthXor = 0
    for (idx in 0 until total) {
        if (!matchesParityGroup(idx, parityGroup)) continue
        val start = idx * maxSliceBytes
        val end = minOf(rawFrameBytes.size, start + maxSliceBytes)
        val len = end - start
        lengthXor = lengthXor xor len
        for (pos in 0 until len) {
            parity[pos] = (parity[pos].toInt() xor rawFrameBytes[start + pos].toInt()).toByte()
        }
    }
    return MediaDatagramMessage.FecParity(
        streamId = meta.streamId,
        epoch = meta.epoch,
        isKeyFrame = meta.isKeyFrame,
        frameSeq = meta.frameSeq,
        fragTotal = total,
        lengthXor = lengthXor,
        parityPayload = parity,
        parityGroup = parityGroup
    )
}

private fun decodeTelemetryMessage(buf: ByteBuffer): MediaDatagramMessage.HostTelemetry? {
    if (buf.remaining() < MEDIA_TELEMETRY_BYTES - 1) return null
    return MediaDatagramMessage.HostTelemetry(buf.int, buf.int, buf.int)
}

private fun decodeMediaFeedbackMessage(buf: ByteBuffer): MediaDatagramMessage.MediaFeedback? {
    if (buf.remaining() < MEDIA_FEEDBACK_BYTES - 1) return null
    return MediaDatagramMessage.MediaFeedback(buf.int, buf.int, buf.int, buf.int, buf.int, buf.int)
}

fun matchesParityGroup(fragIdx: Int, parityGroup: Int): Boolean = when (parityGroup) {
    PARITY_GROUP_EVEN -> (fragIdx and 1) == 0
    PARITY_GROUP_ODD -> (fragIdx and 1) != 0
    else -> true
}
