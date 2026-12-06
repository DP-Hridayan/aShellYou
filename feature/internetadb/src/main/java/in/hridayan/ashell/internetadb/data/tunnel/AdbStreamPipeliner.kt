package `in`.hridayan.ashell.internetadb.data.tunnel

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

private const val ADB_HEADER_BYTES = 24
private const val CMD_CNXN = 0x4e584e43
private const val CMD_STLS = 0x534c5453
private const val CMD_OKAY = 0x59414b4f
private const val CMD_CLSE = 0x45534c43
private const val CMD_WRTE = 0x45545257
private const val MAX_ADB_PAYLOAD = 1024 * 1024
private const val MAX_PIPELINED_WRITES = 24
private const val MAX_PIPELINED_BYTES = 256 * 1024
private const val STREAM_ID_SHIFT = 32
private const val UINT_MASK = 0xFFFFFFFFL

private class StreamCredit {
    var inFlightWrites = 0
    var inFlightBytes = 0
    var syntheticAcksSent = 0
    val pendingSizes = ArrayDeque<Int>()
}

private data class AdbHeader(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val dataLength: Int,
    val magic: Int
) {
    fun isValid(): Boolean = command == magic.inv() && dataLength in 0..MAX_ADB_PAYLOAD
}

/**
 * Pipelines `adbd` `A_WRTE` packets locally over `127.0.0.1:5555` within a strict per-stream
 * credit bound so high-latency WAN RTTs do not throttle scrcpy video to one frame per RTT.
 * Disables itself automatically into zero-overhead passthrough for TLS (`A_STLS`) or non-ADB traffic.
 */
internal class AdbStreamPipeliner {
    private val writeLock = Any()

    @Volatile
    private var passThrough = false

    @Volatile
    private var cnxnSeen = false

    private val streams = ConcurrentHashMap<Long, StreamCredit>()
    private val rxHeader = ByteArray(ADB_HEADER_BYTES)
    private var rxHeaderLen = 0
    private var rxPayloadLeft = 0
    private var rxCmd = 0
    private var rxArg0 = 0
    private var rxArg1 = 0
    private var rxLen = 0

    private val txHeader = ByteArray(ADB_HEADER_BYTES)
    private var txHeaderLen = 0
    private var txPayloadLeft = 0
    private val queuedAcks = ArrayDeque<ByteArray>()

    fun writeClientBytes(out: OutputStream, bytes: ByteArray) {
        synchronized(writeLock) {
            if (passThrough || !cnxnSeen) {
                out.write(bytes)
                out.flush()
                return
            }
            processClientBytesLocked(out, bytes)
            out.flush()
        }
    }

    fun onOutboundSentToClient(out: OutputStream, chunk: ByteArray) {
        if (passThrough) return
        var offset = 0
        while (offset < chunk.size && !passThrough) {
            offset = if (rxPayloadLeft > 0) {
                consumeRxPayload(out, chunk, offset)
            } else {
                consumeRxHeader(out, chunk, offset)
            }
        }
    }

    private fun consumeRxPayload(out: OutputStream, chunk: ByteArray, offset: Int): Int {
        val take = minOf(rxPayloadLeft, chunk.size - offset)
        rxPayloadLeft -= take
        if (rxPayloadLeft == 0) {
            onAdbdMessageComplete(out, rxCmd, rxArg0, rxArg1, rxLen)
        }
        return offset + take
    }

    private fun consumeRxHeader(out: OutputStream, chunk: ByteArray, offset: Int): Int {
        val take = minOf(ADB_HEADER_BYTES - rxHeaderLen, chunk.size - offset)
        System.arraycopy(chunk, offset, rxHeader, rxHeaderLen, take)
        rxHeaderLen += take
        if (rxHeaderLen == ADB_HEADER_BYTES) {
            rxHeaderLen = 0
            handleParsedRxHeader(out)
        }
        return offset + take
    }

    private fun handleParsedRxHeader(out: OutputStream) {
        val hdr = parseHeader(rxHeader)
        if (!hdr.isValid() || hdr.command == CMD_STLS) {
            passThrough = true
            return
        }
        if (hdr.command == CMD_CNXN) cnxnSeen = true
        if (hdr.dataLength == 0) {
            onAdbdMessageComplete(out, hdr.command, hdr.arg0, hdr.arg1, 0)
            return
        }
        rxCmd = hdr.command
        rxArg0 = hdr.arg0
        rxArg1 = hdr.arg1
        rxLen = hdr.dataLength
        rxPayloadLeft = hdr.dataLength
    }

    private fun onAdbdMessageComplete(
        out: OutputStream,
        cmd: Int,
        adbdId: Int,
        clientId: Int,
        length: Int
    ) {
        if (cmd == CMD_CLSE) {
            streams.remove(streamKey(clientId, adbdId))
            return
        }
        if (!cnxnSeen || cmd != CMD_WRTE) return
        val ack = tryIssueCreditLocked(clientId, adbdId, length) ?: return
        emitSyntheticAckLocked(out, ack)
    }

    private fun tryIssueCreditLocked(clientId: Int, adbdId: Int, length: Int): ByteArray? =
        synchronized(writeLock) {
            if (passThrough) return null
            val credit = streams.computeIfAbsent(streamKey(clientId, adbdId)) { StreamCredit() }
            val underCount = credit.inFlightWrites < MAX_PIPELINED_WRITES
            val underBytes = credit.inFlightBytes + length <= MAX_PIPELINED_BYTES
            if (!underCount || !underBytes) return null
            credit.inFlightWrites++
            credit.inFlightBytes += length
            credit.syntheticAcksSent++
            credit.pendingSizes.addLast(length)
            buildReadyPacket(clientId, adbdId)
        }

    private fun emitSyntheticAckLocked(out: OutputStream, ack: ByteArray) {
        synchronized(writeLock) {
            if (passThrough) return
            if (txHeaderLen == 0 && txPayloadLeft == 0) {
                out.write(ack)
                out.flush()
            } else {
                queuedAcks.addLast(ack)
            }
        }
    }

    private fun processClientBytesLocked(out: OutputStream, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            if (txPayloadLeft > 0) {
                val take = minOf(txPayloadLeft, bytes.size - offset)
                out.write(bytes, offset, take)
                txPayloadLeft -= take
                offset += take
                if (txPayloadLeft == 0) flushQueuedAcksLocked(out)
            } else {
                offset = consumeTxHeaderLocked(out, bytes, offset)
                if (passThrough) return
            }
        }
    }

    private fun consumeTxHeaderLocked(out: OutputStream, bytes: ByteArray, offset: Int): Int {
        val take = minOf(ADB_HEADER_BYTES - txHeaderLen, bytes.size - offset)
        System.arraycopy(bytes, offset, txHeader, txHeaderLen, take)
        txHeaderLen += take
        if (txHeaderLen < ADB_HEADER_BYTES) return offset + take

        txHeaderLen = 0
        val hdr = parseHeader(txHeader)
        if (!hdr.isValid() || hdr.command == CMD_STLS) {
            switchToPassThroughLocked(out, bytes, offset + take)
            return bytes.size
        }
        handleValidTxHeaderLocked(out, hdr)
        return offset + take
    }

    private fun handleValidTxHeaderLocked(out: OutputStream, hdr: AdbHeader) {
        val key = streamKey(hdr.arg0, hdr.arg1)
        if (hdr.command == CMD_OKAY && hdr.dataLength == 0 && consumeSyntheticAckLocked(key)) {
            return
        }
        if (hdr.command == CMD_CLSE) streams.remove(key)
        out.write(txHeader)
        txPayloadLeft = hdr.dataLength
        if (txPayloadLeft == 0) flushQueuedAcksLocked(out)
    }

    private fun consumeSyntheticAckLocked(key: Long): Boolean {
        val credit = streams[key] ?: return false
        if (credit.syntheticAcksSent <= 0) return false
        credit.syntheticAcksSent--
        credit.inFlightWrites = (credit.inFlightWrites - 1).coerceAtLeast(0)
        val clearedSize = credit.pendingSizes.removeFirstOrNull() ?: 0
        credit.inFlightBytes = (credit.inFlightBytes - clearedSize).coerceAtLeast(0)
        return true
    }

    private fun switchToPassThroughLocked(out: OutputStream, tail: ByteArray, tailOffset: Int) {
        passThrough = true
        flushQueuedAcksLocked(out)
        out.write(txHeader)
        if (tailOffset < tail.size) out.write(tail, tailOffset, tail.size - tailOffset)
        streams.clear()
    }

    private fun flushQueuedAcksLocked(out: OutputStream) {
        while (queuedAcks.isNotEmpty()) {
            out.write(queuedAcks.removeFirst())
        }
    }
}

private fun parseHeader(bytes: ByteArray): AdbHeader {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return AdbHeader(
        command = buf.int,
        arg0 = buf.int,
        arg1 = buf.int,
        dataLength = buf.int,
        magic = buf.getInt(ADB_HEADER_BYTES - Int.SIZE_BYTES)
    )
}

private fun buildReadyPacket(clientId: Int, adbdId: Int): ByteArray =
    ByteBuffer.allocate(ADB_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(CMD_OKAY)
        .putInt(clientId)
        .putInt(adbdId)
        .putInt(0)
        .putInt(0)
        .putInt(CMD_OKAY.inv())
        .array()

private fun streamKey(clientId: Int, adbdId: Int): Long =
    (clientId.toLong() shl STREAM_ID_SHIFT) or (adbdId.toLong() and UINT_MASK)
