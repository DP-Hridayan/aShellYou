package `in`.hridayan.ashell.internetadb.data.tunnel

private const val MEDIA_FRAME_DEADLINE_MS = 170L
private const val MAX_FRAME_DEADLINE_MS = 420L
private const val RTT_DEADLINE_MARGIN_MS = 110L
private const val NACK_COOLDOWN_MS = 40L
private const val PLI_COOLDOWN_MS = 260L
private const val SLICE_MASK_BITS = 32
private const val ALL_SLICES_MASK = -1
private const val MAX_INFLIGHT_FRAMES = 10

internal data class ReassemblyOutcome(
    val readyFrames: List<ByteArray> = emptyList(),
    val outgoingFeedback: List<ByteArray> = emptyList(),
    val readyEpoch: Int = 0
)

/**
 * Client-side frame reassembler for Lane 2 (`SEG_TYPE_MEDIA_DGRAM`).
 *
 * Emits selective fragment NACKs on out-of-order slice gaps so single-packet drops recover cleanly,
 * enforces strict IDR dependency ordering (preventing dependent P-frame smear), and sheds overdue
 * incomplete delta frames after [MEDIA_FRAME_DEADLINE_MS] with an immediate PLI request.
 */
internal class ClientMediaReassembler(
    private val streamId: Int,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val rttMsProvider: () -> Long = { 0L }
) {
    private class PartialFrame(
        val epoch: Int,
        val frameSeq: Int,
        val isKeyFrame: Boolean,
        val totalFrags: Int,
        val createdAtMs: Long
    ) {
        val parts = arrayOfNulls<ByteArray>(totalFrags)
        var receivedCount = 0
        var highestFragIdx = -1
        var lastNackAtMs = 0L
        var parityPayload: ByteArray? = null
        var parityLenXor = 0

        fun insert(fragIdx: Int, bytes: ByteArray): Boolean {
            if (fragIdx !in 0 until totalFrags || parts[fragIdx] != null) return false
            parts[fragIdx] = bytes
            receivedCount++
            if (fragIdx > highestFragIdx) highestFragIdx = fragIdx
            return true
        }

        fun setParity(lengthXor: Int, parity: ByteArray) {
            if (parityPayload != null) return
            parityLenXor = lengthXor
            parityPayload = parity
        }

        fun tryXorRecover(): Boolean {
            val parity = parityPayload ?: return false
            if (receivedCount != totalFrags - 1) return false
            val missingIdx = (0 until totalFrags).firstOrNull { parts[it] == null } ?: return false
            val recoveredLen = recoverMissingLength(missingIdx)
            if (recoveredLen !in 1..parity.size) return false
            val recovered = parity.copyOf(recoveredLen)
            for (i in 0 until totalFrags) {
                val present = parts[i] ?: continue
                val overlap = minOf(recoveredLen, present.size)
                for (pos in 0 until overlap) {
                    recovered[pos] = (recovered[pos].toInt() xor present[pos].toInt()).toByte()
                }
            }
            return insert(missingIdx, recovered)
        }

        private fun recoverMissingLength(missingIdx: Int): Int {
            var length = parityLenXor
            for (i in 0 until totalFrags) {
                if (i != missingIdx) length = length xor (parts[i]?.size ?: 0)
            }
            return length
        }

        fun isComplete(): Boolean = receivedCount == totalFrags

        fun missingMaskUpToHighest(): Int {
            var mask = 0
            val bound = minOf(highestFragIdx, SLICE_MASK_BITS - 1)
            for (i in 0 until bound) {
                if (parts[i] == null) mask = mask or (1 shl i)
            }
            return mask
        }

        fun fullMissingMask(): Int {
            if (totalFrags > SLICE_MASK_BITS) return ALL_SLICES_MASK
            var mask = 0
            for (i in 0 until totalFrags) {
                if (parts[i] == null) mask = mask or (1 shl i)
            }
            return mask
        }

        fun assemble(): ByteArray {
            val totalBytes = parts.sumOf { it?.size ?: 0 }
            val out = ByteArray(totalBytes)
            var pos = 0
            for (part in parts) {
                val seg = part ?: continue
                System.arraycopy(seg, 0, out, pos, seg.size)
                pos += seg.size
            }
            return out
        }
    }

    private val partials = linkedMapOf<Int, PartialFrame>()
    private var activeEpoch: Int = 0
    private var lastDeliveredSeq: Int = 0
    private var awaitingCleanIdr: Boolean = false
    private var lastPliAtMs: Long = 0L

    @Synchronized
    fun onNewSessionEpoch(epoch: Int) {
        if (epoch <= activeEpoch) return
        activeEpoch = epoch
        lastDeliveredSeq = 0
        awaitingCleanIdr = false
        partials.clear()
    }

    @Synchronized
    fun onSlice(slice: MediaDatagramMessage.Slice): ReassemblyOutcome {
        if (!isMessageEligible(slice.streamId, slice.epoch, slice.frameSeq, slice.isKeyFrame)) {
            return ReassemblyOutcome()
        }
        val nowMs = clockMs()
        if (slice.epoch > activeEpoch) onNewSessionEpoch(slice.epoch)

        val feedback = mutableListOf<ByteArray>()
        val frame = getOrCreatePartial(slice.epoch, slice.frameSeq, slice.isKeyFrame, slice.fragTotal, nowMs)
        frame.insert(slice.fragIdx, slice.payload)
        frame.tryXorRecover()

        if (!frame.isComplete()) {
            maybeEmitNack(frame, nowMs)?.let(feedback::add)
            maybeNackPriorFrame(slice.frameSeq, nowMs, feedback)
        }
        val ready = tryDeliverCompletedFrames(nowMs, feedback)
        return ReassemblyOutcome(readyFrames = ready, outgoingFeedback = feedback, readyEpoch = activeEpoch)
    }

    @Synchronized
    fun onFecParity(fec: MediaDatagramMessage.FecParity): ReassemblyOutcome {
        if (!isMessageEligible(fec.streamId, fec.epoch, fec.frameSeq, fec.isKeyFrame)) {
            return ReassemblyOutcome()
        }
        val nowMs = clockMs()
        if (fec.epoch > activeEpoch) onNewSessionEpoch(fec.epoch)

        val feedback = mutableListOf<ByteArray>()
        val frame = getOrCreatePartial(fec.epoch, fec.frameSeq, fec.isKeyFrame, fec.fragTotal, nowMs)
        frame.setParity(fec.lengthXor, fec.parityPayload)
        frame.tryXorRecover()
        val ready = tryDeliverCompletedFrames(nowMs, feedback)
        return ReassemblyOutcome(readyFrames = ready, outgoingFeedback = feedback, readyEpoch = activeEpoch)
    }

    private fun getOrCreatePartial(
        epoch: Int,
        frameSeq: Int,
        isKeyFrame: Boolean,
        fragTotal: Int,
        nowMs: Long
    ): PartialFrame = partials.getOrPut(frameSeq) {
        evictOldestIfFullLocked()
        PartialFrame(epoch, frameSeq, isKeyFrame, fragTotal, nowMs)
    }

    private fun isMessageEligible(streamIdArg: Int, epoch: Int, frameSeq: Int, isKeyFrame: Boolean): Boolean {
        val epochValid = streamIdArg == streamId && epoch >= activeEpoch
        val isExpectedFrame = epoch > activeEpoch || frameSeq > lastDeliveredSeq
        val keyDependencyOk = isKeyFrame || !awaitingCleanIdr || epoch > activeEpoch
        return epochValid && isExpectedFrame && keyDependencyOk
    }

    @Synchronized
    fun sweepExpired(): ReassemblyOutcome {
        val nowMs = clockMs()
        val feedback = mutableListOf<ByteArray>()
        expireOverdueFrames(nowMs, feedback)
        val ready = tryDeliverCompletedFrames(nowMs, feedback)
        return ReassemblyOutcome(readyFrames = ready, outgoingFeedback = feedback, readyEpoch = activeEpoch)
    }

    private fun tryDeliverCompletedFrames(nowMs: Long, feedback: MutableList<ByteArray>): List<ByteArray> {
        val ready = mutableListOf<ByteArray>()
        val completedIdrSeq = partials.values.lastOrNull { it.isKeyFrame && it.isComplete() }?.frameSeq
        if (completedIdrSeq != null) {
            partials.keys.filter { it < completedIdrSeq }.forEach(partials::remove)
            val idr = partials.remove(completedIdrSeq) ?: return ready
            awaitingCleanIdr = false
            lastDeliveredSeq = completedIdrSeq
            ready += idr.assemble()
        }
        var next = if (awaitingCleanIdr) null else partials[lastDeliveredSeq + 1]
        while (next != null && next.isComplete()) {
            partials.remove(next.frameSeq)
            lastDeliveredSeq = next.frameSeq
            ready += next.assemble()
            next = partials[lastDeliveredSeq + 1]
        }
        expireOverdueFrames(nowMs, feedback)
        return ready
    }

    private fun currentDeadlineMs(): Long {
        val rtt = rttMsProvider()
        val target = if (rtt > 0L) rtt + RTT_DEADLINE_MARGIN_MS else MEDIA_FRAME_DEADLINE_MS
        return target.coerceIn(MEDIA_FRAME_DEADLINE_MS, MAX_FRAME_DEADLINE_MS)
    }

    private fun expireOverdueFrames(nowMs: Long, feedback: MutableList<ByteArray>) {
        val deadlineMs = currentDeadlineMs()
        val expiredSeqs = partials.values
            .filter { nowMs - it.createdAtMs >= deadlineMs }
            .map { it.frameSeq }
        if (expiredSeqs.isEmpty()) return
        expiredSeqs.forEach(partials::remove)
        awaitingCleanIdr = true
        emitPliIfDue(nowMs)?.let(feedback::add)
    }

    private fun maybeEmitNack(frame: PartialFrame, nowMs: Long): ByteArray? {
        if (nowMs - frame.lastNackAtMs < NACK_COOLDOWN_MS) return null
        val mask = frame.missingMaskUpToHighest()
        if (mask == 0) return null
        frame.lastNackAtMs = nowMs
        return MediaSliceCodec.encodeNack(
            MediaDatagramMessage.Nack(streamId, activeEpoch, frame.frameSeq, mask)
        )
    }

    private fun maybeNackPriorFrame(newerSeq: Int, nowMs: Long, feedback: MutableList<ByteArray>) {
        val prior = partials[newerSeq - 1] ?: return
        if (prior.isComplete() || nowMs - prior.lastNackAtMs < NACK_COOLDOWN_MS) return
        val mask = prior.fullMissingMask()
        if (mask == 0) return
        prior.lastNackAtMs = nowMs
        feedback += MediaSliceCodec.encodeNack(
            MediaDatagramMessage.Nack(streamId, activeEpoch, prior.frameSeq, mask)
        )
    }

    private fun emitPliIfDue(nowMs: Long): ByteArray? {
        if (nowMs - lastPliAtMs < PLI_COOLDOWN_MS) return null
        lastPliAtMs = nowMs
        return MediaSliceCodec.encodePli(
            MediaDatagramMessage.Pli(streamId, activeEpoch, lastDeliveredSeq)
        )
    }

    private fun evictOldestIfFullLocked() {
        while (partials.size >= MAX_INFLIGHT_FRAMES) {
            val oldestKey = partials.keys.firstOrNull() ?: break
            partials.remove(oldestKey)
        }
    }
}
