package `in`.hridayan.ashell.internetadb.data.tunnel

import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

private const val MAX_PIPELINED_WRITES = 8
private const val MAX_PIPELINED_BYTES = 64 * 1024
private const val MIN_ADAPTIVE_WRITES = 1
private const val MIN_ADAPTIVE_BYTES = 8 * 1024
private const val ADAPTIVE_BYTES_STEP = 8 * 1024
private const val LOW_QUEUE_DELAY_MS = 25L
private const val HIGH_QUEUE_DELAY_MS = 70L
private const val MIN_RTT_UP_OLD_WEIGHT = 31L
private const val MIN_RTT_UP_DIVISOR = 32L
private const val RECOVERY_NUMERATOR = 3
private const val RECOVERY_DENOMINATOR = 4

private data class PendingCredit(val size: Int, val sentAtMs: Long)

private class StreamCredit {
    var inFlightWrites = 0
    var inFlightBytes = 0
    var syntheticAcksSent = 0
    var allowedWrites = MAX_PIPELINED_WRITES
    var allowedBytes = MAX_PIPELINED_BYTES
    var minAckRttMs = 0L
    val pending = ArrayDeque<PendingCredit>()
}

private class ClientWriteGate {
    var awaitingAdbdOkay = false
    val pendingPackets = ArrayDeque<ByteArray>()
}

/**
 * Pipelines `adbd` `A_WRTE` packets locally over `127.0.0.1:5555` with queue-delay adaptation and
 * paces pipelined client `A_WRTE` bursts per-stream so `adbd` never receives back-to-back writes.
 */
internal class AdbStreamPipeliner(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val isTransportBackpressured: () -> Boolean = { false }
) {
    private val writeLock = Any()

    @Volatile
    private var passThrough = false

    @Volatile
    private var cnxnSeen = false

    @Volatile
    private var lastKnownOut: OutputStream? = null

    private val streams = ConcurrentHashMap<Long, StreamCredit>()
    private val clientGates = ConcurrentHashMap<Long, ClientWriteGate>()

    private val filter = AdbOutboundFilter(
        decideAction = ::decideTxActionLocked,
        onCaptured = ::onCapturedClientWriteLocked,
        onSwitchToPassThrough = ::onTxSwitchToPassThroughLocked
    )
    private val observer = AdbMessageObserver(
        onSwitchToPassThrough = { passThrough = true },
        onCompleteMessage = ::handleOutboundMessage
    )

    fun writeClientBytes(out: OutputStream, bytes: ByteArray) {
        synchronized(writeLock) {
            lastKnownOut = out
            if (passThrough || !cnxnSeen) {
                out.write(bytes)
                out.flush()
                return
            }
            filter.writeFiltered(out, bytes)
            out.flush()
        }
    }

    fun onOutboundSentToClient(out: OutputStream, chunk: ByteArray) {
        lastKnownOut = out
        if (passThrough) return
        observer.consume(chunk)
    }

    private fun handleOutboundMessage(hdr: AdbHeader) {
        if (hdr.command == CMD_CNXN) {
            cnxnSeen = true
            return
        }
        val key = adbStreamKey(hdr.arg1, hdr.arg0)
        when (hdr.command) {
            CMD_CLSE -> {
                streams.remove(key)
                clientGates.remove(key)
            }
            CMD_OKAY -> onAdbdOkayReceived(key)
            CMD_WRTE -> if (cnxnSeen) enqueueSyntheticAck(key, hdr.arg1, hdr.arg0, hdr.dataLength)
        }
    }

    private fun enqueueSyntheticAck(key: Long, clientId: Int, adbdId: Int, length: Int) {
        if (isTransportBackpressured()) return
        val credit = streams.computeIfAbsent(key) { StreamCredit() }
        synchronized(writeLock) {
            val out = lastKnownOut
            if (passThrough || out == null) return
            val underCount = credit.inFlightWrites < credit.allowedWrites
            val underBytes = credit.inFlightBytes + length <= credit.allowedBytes
            if (!underCount || !underBytes) return
            credit.inFlightWrites++
            credit.inFlightBytes += length
            credit.syntheticAcksSent++
            credit.pending.addLast(PendingCredit(length, clockMs()))
            filter.enqueueOrWrite(out, buildAdbReadyPacket(clientId, adbdId), passThrough = false)
        }
    }

    private fun onAdbdOkayReceived(key: Long) {
        synchronized(writeLock) {
            val gate = clientGates[key] ?: return
            val next = gate.pendingPackets.removeFirstOrNull()
            if (next == null) {
                gate.awaitingAdbdOkay = false
                return
            }
            lastKnownOut?.let { filter.enqueueOrWrite(it, next, passThrough) }
        }
    }

    private fun decideTxActionLocked(hdr: AdbHeader): AdbFilterAction {
        val key = adbStreamKey(hdr.arg0, hdr.arg1)
        return when {
            hdr.command == CMD_OKAY && hdr.dataLength == 0 && consumeSyntheticAckLocked(key) -> AdbFilterAction.DROP
            hdr.command == CMD_CLSE -> {
                streams.remove(key)
                clientGates.remove(key)
                AdbFilterAction.PASS
            }
            hdr.command == CMD_WRTE -> {
                val gate = clientGates.computeIfAbsent(key) { ClientWriteGate() }
                if (gate.awaitingAdbdOkay) {
                    AdbFilterAction.CAPTURE
                } else {
                    gate.awaitingAdbdOkay = true
                    AdbFilterAction.PASS
                }
            }
            else -> AdbFilterAction.PASS
        }
    }

    private fun onCapturedClientWriteLocked(hdr: AdbHeader, packet: ByteArray) {
        val gate = clientGates.computeIfAbsent(adbStreamKey(hdr.arg0, hdr.arg1)) { ClientWriteGate() }
        if (!gate.awaitingAdbdOkay) {
            gate.awaitingAdbdOkay = true
            lastKnownOut?.let { filter.enqueueOrWrite(it, packet, passThrough) }
        } else {
            gate.pendingPackets.addLast(packet)
        }
    }

    private fun onTxSwitchToPassThroughLocked() {
        passThrough = true
        val out = lastKnownOut
        if (out != null) {
            clientGates.values.forEach { gate ->
                while (gate.pendingPackets.isNotEmpty()) out.write(gate.pendingPackets.removeFirst())
            }
        }
        streams.clear()
        clientGates.clear()
    }

    private fun consumeSyntheticAckLocked(key: Long): Boolean {
        val credit = streams[key] ?: return false
        if (credit.syntheticAcksSent <= 0) return false
        credit.syntheticAcksSent--
        credit.inFlightWrites = (credit.inFlightWrites - 1).coerceAtLeast(0)
        val entry = credit.pending.removeFirstOrNull()
        val prevInFlight = credit.inFlightBytes
        credit.inFlightBytes = (prevInFlight - (entry?.size ?: 0)).coerceAtLeast(0)
        if (entry != null) adjustWindowFromAckRtt(credit, entry, prevInFlight)
        return true
    }

    private fun adjustWindowFromAckRtt(credit: StreamCredit, entry: PendingCredit, inFlightBeforeAck: Int) {
        val rtt = (clockMs() - entry.sentAtMs).coerceAtLeast(0L)
        credit.minAckRttMs = if (credit.minAckRttMs == 0L || rtt < credit.minAckRttMs) {
            rtt
        } else {
            (credit.minAckRttMs * MIN_RTT_UP_OLD_WEIGHT + rtt) / MIN_RTT_UP_DIVISOR
        }
        val queueDelay = rtt - credit.minAckRttMs
        val nearWindowFull = inFlightBeforeAck * RECOVERY_DENOMINATOR >= credit.allowedBytes * RECOVERY_NUMERATOR
        if (queueDelay > HIGH_QUEUE_DELAY_MS) {
            credit.allowedWrites = maxOf(MIN_ADAPTIVE_WRITES, credit.allowedWrites - 2)
            credit.allowedBytes = maxOf(
                MIN_ADAPTIVE_BYTES,
                credit.allowedBytes * RECOVERY_NUMERATOR / RECOVERY_DENOMINATOR
            )
        } else if (queueDelay <= LOW_QUEUE_DELAY_MS && nearWindowFull) {
            credit.allowedWrites = minOf(MAX_PIPELINED_WRITES, credit.allowedWrites + 1)
            credit.allowedBytes = minOf(MAX_PIPELINED_BYTES, credit.allowedBytes + ADAPTIVE_BYTES_STEP)
        }
    }
}
