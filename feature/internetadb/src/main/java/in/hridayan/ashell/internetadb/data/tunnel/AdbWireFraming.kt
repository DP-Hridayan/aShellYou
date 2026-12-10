package `in`.hridayan.ashell.internetadb.data.tunnel

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val ADB_HEADER_BYTES = 24
internal const val CMD_CNXN = 0x4e584e43
internal const val CMD_STLS = 0x534c5453
internal const val CMD_OKAY = 0x59414b4f
internal const val CMD_CLSE = 0x45534c43
internal const val CMD_WRTE = 0x45545257
private const val MAX_ADB_PAYLOAD = 1024 * 1024
private const val STREAM_ID_SHIFT = 32
private const val UINT_MASK = 0xFFFFFFFFL

internal data class AdbHeader(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val dataLength: Int,
    val magic: Int
) {
    fun isValid(): Boolean = command == magic.inv() && dataLength in 0..MAX_ADB_PAYLOAD
}

internal enum class AdbFilterAction {
    PASS,
    DROP,
    CAPTURE
}

internal fun parseAdbHeader(bytes: ByteArray): AdbHeader {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return AdbHeader(
        command = buf.int,
        arg0 = buf.int,
        arg1 = buf.int,
        dataLength = buf.int,
        magic = buf.getInt(ADB_HEADER_BYTES - Int.SIZE_BYTES)
    )
}

internal fun buildAdbReadyPacket(arg0: Int, arg1: Int): ByteArray =
    ByteBuffer.allocate(ADB_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(CMD_OKAY)
        .putInt(arg0)
        .putInt(arg1)
        .putInt(0)
        .putInt(0)
        .putInt(CMD_OKAY.inv())
        .array()

internal fun adbStreamKey(firstId: Int, secondId: Int): Long =
    (firstId.toLong() shl STREAM_ID_SHIFT) or (secondId.toLong() and UINT_MASK)

/**
 * Incremental parser for an observed ADB byte stream that notifies when complete packets arrive
 * and drops into passthrough on TLS upgrades or non-ADB traffic.
 */
internal class AdbMessageObserver(
    private val onSwitchToPassThrough: () -> Unit,
    private val onCompleteMessage: (AdbHeader) -> Unit
) {
    private val headerBuf = ByteArray(ADB_HEADER_BYTES)
    private var headerLen = 0
    private var payloadLeft = 0
    private var activeHdr: AdbHeader? = null
    private var stopped = false

    fun consume(chunk: ByteArray) {
        consumeFrom(chunk, startOffset = 0, stopWhen = { false })
    }

    fun consumeUntil(chunk: ByteArray, startOffset: Int = 0, stopWhen: () -> Boolean): Int =
        consumeFrom(chunk, startOffset, stopWhen)

    private fun consumeFrom(chunk: ByteArray, startOffset: Int, stopWhen: () -> Boolean): Int {
        var offset = startOffset
        while (offset < chunk.size && !stopped && !stopWhen()) {
            offset = if (payloadLeft > 0) consumePayload(chunk, offset) else consumeHeader(chunk, offset)
        }
        return offset
    }

    private fun consumePayload(chunk: ByteArray, offset: Int): Int {
        val take = minOf(payloadLeft, chunk.size - offset)
        payloadLeft -= take
        if (payloadLeft == 0) {
            activeHdr?.let(onCompleteMessage)
            activeHdr = null
        }
        return offset + take
    }

    private fun consumeHeader(chunk: ByteArray, offset: Int): Int {
        val take = minOf(ADB_HEADER_BYTES - headerLen, chunk.size - offset)
        System.arraycopy(chunk, offset, headerBuf, headerLen, take)
        headerLen += take
        if (headerLen == ADB_HEADER_BYTES) {
            headerLen = 0
            val hdr = parseAdbHeader(headerBuf)
            if (!hdr.isValid() || hdr.command == CMD_STLS) {
                stopped = true
                onSwitchToPassThrough()
            } else if (hdr.dataLength == 0) {
                onCompleteMessage(hdr)
            } else {
                activeHdr = hdr
                payloadLeft = hdr.dataLength
            }
        }
        return offset + take
    }
}

/**
 * Filters or captures complete ADB packets headed toward [OutputStream] while flushing out-of-band
 * injections only at clean ADB packet boundaries.
 */
internal class AdbOutboundFilter(
    private val decideAction: (AdbHeader) -> AdbFilterAction,
    private val onCaptured: (AdbHeader, ByteArray) -> Unit,
    private val onSwitchToPassThrough: () -> Unit
) {
    private val headerBuf = ByteArray(ADB_HEADER_BYTES)
    private var headerLen = 0
    private var payloadLeft = 0
    private var mode = AdbFilterAction.PASS
    private var captureHdr: AdbHeader? = null
    private val captureBuf = ByteArrayOutputStream()
    private val queuedPackets = ArrayDeque<ByteArray>()

    fun isAtMessageBoundary(): Boolean = headerLen == 0 && payloadLeft == 0

    fun enqueueOrWrite(out: OutputStream, packet: ByteArray, passThrough: Boolean) {
        if (!passThrough && isAtMessageBoundary()) {
            out.write(packet)
            out.flush()
        } else {
            queuedPackets.addLast(packet)
        }
    }

    fun writeFiltered(out: OutputStream, bytes: ByteArray) {
        var offset = 0
        var broken = false
        while (offset < bytes.size && !broken) {
            if (payloadLeft > 0) {
                offset = processPayload(out, bytes, offset)
            } else {
                val prev = offset
                offset = processHeader(out, bytes, offset)
                broken = offset < 0 || (prev == offset)
            }
        }
    }

    fun flushQueued(out: OutputStream) {
        while (queuedPackets.isNotEmpty()) {
            out.write(queuedPackets.removeFirst())
        }
    }

    private fun processPayload(out: OutputStream, bytes: ByteArray, offset: Int): Int {
        val take = minOf(payloadLeft, bytes.size - offset)
        when (mode) {
            AdbFilterAction.PASS -> out.write(bytes, offset, take)
            AdbFilterAction.CAPTURE -> captureBuf.write(bytes, offset, take)
            AdbFilterAction.DROP -> Unit
        }
        payloadLeft -= take
        if (payloadLeft == 0) finishMessage(out)
        return offset + take
    }

    private fun processHeader(out: OutputStream, bytes: ByteArray, offset: Int): Int {
        val take = minOf(ADB_HEADER_BYTES - headerLen, bytes.size - offset)
        System.arraycopy(bytes, offset, headerBuf, headerLen, take)
        headerLen += take
        if (headerLen < ADB_HEADER_BYTES) return offset + take

        headerLen = 0
        val hdr = parseAdbHeader(headerBuf)
        if (!hdr.isValid() || hdr.command == CMD_STLS) {
            switchToPassThrough(out, bytes, offset + take)
            return -1
        }
        applyValidHeader(out, hdr)
        return offset + take
    }

    private fun applyValidHeader(out: OutputStream, hdr: AdbHeader) {
        mode = decideAction(hdr)
        payloadLeft = hdr.dataLength
        when (mode) {
            AdbFilterAction.PASS -> {
                out.write(headerBuf)
                if (payloadLeft == 0) flushQueued(out)
            }
            AdbFilterAction.CAPTURE -> {
                captureHdr = hdr
                captureBuf.reset()
                captureBuf.write(headerBuf)
                if (payloadLeft == 0) finishMessage(out)
            }
            AdbFilterAction.DROP -> if (payloadLeft == 0) flushQueued(out)
        }
    }

    private fun finishMessage(out: OutputStream) {
        if (mode == AdbFilterAction.CAPTURE) {
            val hdr = captureHdr
            captureHdr = null
            if (hdr != null) onCaptured(hdr, captureBuf.toByteArray())
            captureBuf.reset()
        }
        flushQueued(out)
    }

    private fun switchToPassThrough(out: OutputStream, tail: ByteArray, tailOffset: Int) {
        onSwitchToPassThrough()
        flushQueued(out)
        out.write(headerBuf)
        if (tailOffset < tail.size) out.write(tail, tailOffset, tail.size - tailOffset)
    }
}
