package `in`.hridayan.ashell.internetadb.data.tunnel

import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

private const val MAX_CLIENT_PIPELINED_WRITES = 6
private const val MAX_CLIENT_PIPELINED_BYTES = 16 * 1024
private const val MAX_PIPELINED_PACKET_BYTES = 4096

private class ClientStreamCredit {
    var inFlightWrites = 0
    var inFlightBytes = 0
    var syntheticAcksSent = 0
    val pendingSizes = ArrayDeque<Int>()
}

/**
 * Pipelines small interactive ADB `A_WRTE` packets (scrcpy touch/control events and keystrokes)
 * on the controller loopback bridge so swipes do not stall one full WAN RTT per touch event.
 */
internal class ClientAdbPipeliner {
    private val writeLock = Any()

    @Volatile
    private var passThrough = false

    @Volatile
    private var cnxnSeen = false

    @Volatile
    private var lastKnownOut: OutputStream? = null

    private val streams = ConcurrentHashMap<Long, ClientStreamCredit>()

    private val filter = AdbOutboundFilter(
        decideAction = ::decideRxActionLocked,
        onCaptured = { _, _ -> },
        onSwitchToPassThrough = {
            passThrough = true
            streams.clear()
        }
    )
    private val preCnxnObserver = AdbMessageObserver(
        onSwitchToPassThrough = { passThrough = true },
        onCompleteMessage = { hdr -> if (hdr.command == CMD_CNXN) cnxnSeen = true }
    )
    private val observer = AdbMessageObserver(
        onSwitchToPassThrough = { passThrough = true },
        onCompleteMessage = ::handleLocalMessage
    )

    fun writeRemoteBytes(out: OutputStream, bytes: ByteArray) {
        synchronized(writeLock) {
            lastKnownOut = out
            if (passThrough) {
                out.write(bytes)
                out.flush()
                return
            }
            var offset = 0
            if (!cnxnSeen) {
                val nextOffset = preCnxnObserver.consumeUntil(bytes, 0) { cnxnSeen }
                out.write(bytes, 0, nextOffset)
                offset = nextOffset
            }
            if (offset < bytes.size) {
                val tail = if (offset == 0) bytes else bytes.copyOfRange(offset, bytes.size)
                if (passThrough) out.write(tail) else filter.writeFiltered(out, tail)
            }
            out.flush()
        }
    }

    fun onLocalChunkSentToRemote(out: OutputStream, chunk: ByteArray) {
        lastKnownOut = out
        if (passThrough || !cnxnSeen) return
        observer.consume(chunk)
    }

    private fun handleLocalMessage(hdr: AdbHeader) {
        val key = adbStreamKey(hdr.arg0, hdr.arg1)
        when (hdr.command) {
            CMD_CLSE -> streams.remove(key)
            CMD_WRTE -> {
                if (cnxnSeen && hdr.dataLength in 1..MAX_PIPELINED_PACKET_BYTES) {
                    enqueueSyntheticOkay(key, remoteId = hdr.arg1, localId = hdr.arg0, length = hdr.dataLength)
                }
            }
        }
    }

    private fun enqueueSyntheticOkay(key: Long, remoteId: Int, localId: Int, length: Int) {
        val credit = streams.computeIfAbsent(key) { ClientStreamCredit() }
        synchronized(writeLock) {
            val out = lastKnownOut
            if (passThrough || out == null) return
            val underCount = credit.inFlightWrites < MAX_CLIENT_PIPELINED_WRITES
            val underBytes = credit.inFlightBytes + length <= MAX_CLIENT_PIPELINED_BYTES
            if (!underCount || !underBytes) return
            credit.inFlightWrites++
            credit.inFlightBytes += length
            credit.syntheticAcksSent++
            credit.pendingSizes.addLast(length)
            filter.enqueueOrWrite(out, buildAdbReadyPacket(remoteId, localId), passThrough = false)
        }
    }

    private fun decideRxActionLocked(hdr: AdbHeader): AdbFilterAction {
        if (hdr.command == CMD_CNXN) {
            cnxnSeen = true
            return AdbFilterAction.PASS
        }
        val key = adbStreamKey(hdr.arg1, hdr.arg0)
        if (hdr.command == CMD_CLSE) {
            streams.remove(key)
            return AdbFilterAction.PASS
        }
        if (hdr.command == CMD_OKAY && hdr.dataLength == 0 && consumeSyntheticAckLocked(key)) {
            return AdbFilterAction.DROP
        }
        return AdbFilterAction.PASS
    }

    private fun consumeSyntheticAckLocked(key: Long): Boolean {
        val credit = streams[key] ?: return false
        if (credit.syntheticAcksSent <= 0) return false
        credit.syntheticAcksSent--
        credit.inFlightWrites = (credit.inFlightWrites - 1).coerceAtLeast(0)
        val cleared = credit.pendingSizes.removeFirstOrNull() ?: 0
        credit.inFlightBytes = (credit.inFlightBytes - cleared).coerceAtLeast(0)
        return true
    }
}
