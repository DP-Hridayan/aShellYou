package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

internal const val INTERACTIVE_DATA_BYTES = 1024
internal const val WINDOW_UPDATE_EMIT_BYTES = 4 * 1024
internal const val WINDOW_DELTA_BYTES = 4
internal const val MUX_CAP_DIRECT_MEDIA = 1
private const val RELAY_INITIAL_WINDOW_BYTES = 192 * 1024
private const val RELAY_MIN_WINDOW_BYTES = 64 * 1024
private const val RELAY_MAX_WINDOW_BYTES = 512 * 1024
private const val UDP_INITIAL_WINDOW_BYTES = 256 * 1024
private const val UDP_MIN_WINDOW_BYTES = 96 * 1024
private const val UDP_MAX_WINDOW_BYTES = 512 * 1024
private const val WINDOW_STEP_BYTES = 16 * 1024
private const val QUEUE_RTT_INFLATION_MS = 60L
private const val BASE_RTT_CREEP_MARGIN_MS = 20L
private const val BASE_RTT_OLD_WEIGHT = 15L
private const val BASE_RTT_DIVISOR = 16L
private const val BACKPRESSURE_NUMERATOR = 3
private const val BACKPRESSURE_DENOMINATOR = 4

internal fun encodeWindowDelta(deltaBytes: Int): ByteArray =
    ByteBuffer.allocate(WINDOW_DELTA_BYTES).order(ByteOrder.BIG_ENDIAN).putInt(deltaBytes).array()

internal fun decodeWindowDelta(payload: ByteArray): Int? {
    if (payload.size != WINDOW_DELTA_BYTES) return null
    return ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN).int
}

/**
 * End-to-end bulk `DATA` byte window driven by peer [FrameType.WINDOW_UPDATE] credits so
 * WebSocket TCP queues and slower host uplinks cannot accumulate multi-second video backlogs.
 * Control frames and small interactive writes bypass this gate completely.
 */
internal class MuxFlowWindow(isRelayMode: Boolean) {
    private val minWindowBytes = if (isRelayMode) RELAY_MIN_WINDOW_BYTES else UDP_MIN_WINDOW_BYTES
    private val maxWindowBytes = if (isRelayMode) RELAY_MAX_WINDOW_BYTES else UDP_MAX_WINDOW_BYTES
    private var peerWindowEnabled = false
    private var windowBytes = if (isRelayMode) RELAY_INITIAL_WINDOW_BYTES else UDP_INITIAL_WINDOW_BYTES
    private var inFlightBytes = 0
    private var baseRttMs = 0L

    fun isBulkFrame(frame: MultiplexedFrame): Boolean =
        frame.type == FrameType.DATA && frame.payload.size > INTERACTIVE_DATA_BYTES

    fun canSendBulkLocked(): Boolean = !peerWindowEnabled || inFlightBytes < windowBytes

    fun isBackpressuredLocked(): Boolean =
        peerWindowEnabled && inFlightBytes * BACKPRESSURE_DENOMINATOR >= windowBytes * BACKPRESSURE_NUMERATOR

    fun onBulkSentLocked(payloadBytes: Int) {
        if (peerWindowEnabled) inFlightBytes += payloadBytes
    }

    fun onPeerWindowUpdateLocked(deltaBytes: Int) {
        peerWindowEnabled = true
        if (deltaBytes > 0) {
            inFlightBytes = maxOf(0, inFlightBytes - deltaBytes)
        }
    }

    fun onRttSampleLocked(rttMs: Long) {
        if (rttMs <= 0L) return
        if (baseRttMs == 0L || rttMs < baseRttMs) {
            baseRttMs = rttMs
        } else if (rttMs <= baseRttMs + BASE_RTT_CREEP_MARGIN_MS) {
            baseRttMs = (baseRttMs * BASE_RTT_OLD_WEIGHT + rttMs) / BASE_RTT_DIVISOR
        }
        val queueDelay = rttMs - baseRttMs
        if (queueDelay > QUEUE_RTT_INFLATION_MS) {
            windowBytes = maxOf(minWindowBytes, windowBytes - WINDOW_STEP_BYTES)
        } else if (inFlightBytes * 2 >= windowBytes) {
            windowBytes = minOf(maxWindowBytes, windowBytes + WINDOW_STEP_BYTES)
        }
    }
}

/** Coalesces delivered bulk payload bytes and emits non-blocking [FrameType.WINDOW_UPDATE] frames. */
internal class RxWindowCreditAccumulator(
    private val controlStreamId: Int,
    private val sendControl: (MultiplexedFrame) -> Unit
) {
    private val accumulated = AtomicInteger(0)

    fun announceSupported() {
        sendControl(
            MultiplexedFrame(
                FrameType.WINDOW_UPDATE,
                controlStreamId,
                flags = MUX_CAP_DIRECT_MEDIA,
                payload = encodeWindowDelta(0)
            )
        )
    }

    fun onDataDelivered(payloadBytes: Int) {
        if (payloadBytes <= INTERACTIVE_DATA_BYTES) return
        if (accumulated.addAndGet(payloadBytes) >= WINDOW_UPDATE_EMIT_BYTES) flush()
    }

    fun flush() {
        val delta = accumulated.getAndSet(0)
        if (delta > 0) {
            sendControl(MultiplexedFrame(FrameType.WINDOW_UPDATE, controlStreamId, payload = encodeWindowDelta(delta)))
        }
    }
}
