package `in`.hridayan.ashell.internetadb.data.tunnel

private const val MEDIA_FRAME_DEADLINE_MS = 170L
private const val MAX_SMALL_FRAME_DEADLINE_MS = 420L
private const val MAX_DELTA_FRAME_DEADLINE_MS = 520L
private const val MAX_KEYFRAME_DEADLINE_MS = 1_250L
private const val RTT_DEADLINE_MARGIN_MS = 110L
private const val NACK_COOLDOWN_MS = 40L
private const val MIN_PLI_COOLDOWN_MS = 900L
private const val PLI_RTT_MULTIPLIER = 3L
private const val SLICE_MASK_BITS = 32
private const val ALL_SLICES_MASK = -1
private const val MAX_INFLIGHT_FRAMES = 10
private const val PARITY_SLOT_COUNT = 3
private const val DEFAULT_ESTIMATED_BPS = 800_000L
private const val MIN_ESTIMATED_BPS = 100_000L
private const val BITS_PER_KB_MS = 8_000L
private const val RTT_DEADLINE_SCALE_NUM = 3L
private const val RTT_DEADLINE_SCALE_DEN = 2L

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
    private val rttMsProvider: () -> Long = { 0L },
    private val estimatedBpsProvider: () -> Int = { DEFAULT_ESTIMATED_BPS.toInt() }
) {
    private data class ParitySlot(val lengthXor: Int, val payload: ByteArray)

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
        var lastActivityAtMs = createdAtMs
        private val parities = arrayOfNulls<ParitySlot>(PARITY_SLOT_COUNT)

        fun insert(fragIdx: Int, bytes: ByteArray, nowMs: Long = createdAtMs): Boolean {
            if (fragIdx !in 0 until totalFrags || parts[fragIdx] != null) return false
            parts[fragIdx] = bytes
            receivedCount++
            lastActivityAtMs = nowMs
            if (fragIdx > highestFragIdx) highestFragIdx = fragIdx
            return true
        }

        fun setParity(
            lengthXor: Int,
            parity: ByteArray,
            parityGroup: Int = PARITY_GROUP_ALL,
            nowMs: Long = createdAtMs
        ) {
            val slot = parityGroup.coerceIn(0, PARITY_SLOT_COUNT - 1)
            if (parities[slot] != null) return
            parities[slot] = ParitySlot(lengthXor, parity)
            lastActivityAtMs = nowMs
        }

        fun tryXorRecover(nowMs: Long = createdAtMs): Boolean {
            var recoveredAny = false
            for (group in 0 until PARITY_SLOT_COUNT) {
                val slot = parities[group] ?: continue
                if (tryRecoverGroup(group, slot, nowMs)) recoveredAny = true
            }
            return recoveredAny
        }

        private fun tryRecoverGroup(group: Int, slot: ParitySlot, nowMs: Long): Boolean {
            val missingIdx = singleMissingInGroup(group) ?: return false
            val recoveredLen = recoverMissingLength(missingIdx, group, slot.lengthXor)
            val validLen = recoveredLen in 1..slot.payload.size
            if (!validLen) return false
            val recovered = xorMissingPayload(group, slot.payload, recoveredLen)
            return insert(missingIdx, recovered, nowMs)
        }

        private fun singleMissingInGroup(group: Int): Int? {
            var foundIdx = -1
            for (i in 0 until totalFrags) {
                if (matchesParityGroup(i, group) && parts[i] == null) {
                    if (foundIdx >= 0) return null
                    foundIdx = i
                }
            }
            return foundIdx.takeIf { it >= 0 }
        }

        private fun xorMissingPayload(group: Int, parity: ByteArray, recoveredLen: Int): ByteArray {
            val recovered = parity.copyOf(recoveredLen)
            for (i in 0 until totalFrags) {
                val present = if (matchesParityGroup(i, group)) parts[i] else null
                if (present != null) {
                    val overlap = minOf(recoveredLen, present.size)
                    for (pos in 0 until overlap) {
                        recovered[pos] = (recovered[pos].toInt() xor present[pos].toInt()).toByte()
                    }
                }
            }
            return recovered
        }

        private fun recoverMissingLength(missingIdx: Int, group: Int, lengthXor: Int): Int {
            var length = lengthXor
            for (i in 0 until totalFrags) {
                if (i != missingIdx && matchesParityGroup(i, group)) length = length xor (parts[i]?.size ?: 0)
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
    private var expiredSinceDrain: Int = 0
    private var peakQueueDelaySinceDrainMs: Long = 0L

    @Synchronized
    fun drainTelemetrySnapshot(): Pair<Int, Long> {
        val snapshot = expiredSinceDrain to peakQueueDelaySinceDrainMs
        expiredSinceDrain = 0
        peakQueueDelaySinceDrainMs = 0L
        return snapshot
    }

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
        frame.insert(slice.fragIdx, slice.payload, nowMs)
        frame.tryXorRecover(nowMs)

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
        frame.setParity(fec.lengthXor, fec.parityPayload, fec.parityGroup, nowMs)
        frame.tryXorRecover(nowMs)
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
            peakQueueDelaySinceDrainMs = maxOf(peakQueueDelaySinceDrainMs, nowMs - idr.createdAtMs)
            awaitingCleanIdr = false
            lastDeliveredSeq = completedIdrSeq
            ready += idr.assemble()
        }
        var next = if (awaitingCleanIdr) null else partials[lastDeliveredSeq + 1]
        while (next != null && next.isComplete()) {
            partials.remove(next.frameSeq)
            peakQueueDelaySinceDrainMs = maxOf(peakQueueDelaySinceDrainMs, nowMs - next.createdAtMs)
            lastDeliveredSeq = next.frameSeq
            ready += next.assemble()
            next = partials[lastDeliveredSeq + 1]
        }
        expireOverdueFrames(nowMs, feedback)
        return ready
    }

    private fun deadlineFor(frame: PartialFrame): Pair<Long, Long> {
        val rtt = rttMsProvider()
        val smallDeadline = (if (rtt > 0L) rtt + RTT_DEADLINE_MARGIN_MS else MEDIA_FRAME_DEADLINE_MS)
            .coerceIn(MEDIA_FRAME_DEADLINE_MS, MAX_SMALL_FRAME_DEADLINE_MS)
        if (frame.totalFrags <= 2) return smallDeadline to smallDeadline
        val bps = maxOf(MIN_ESTIMATED_BPS, estimatedBpsProvider().toLong())
        val expectedTxMs = (frame.totalFrags.toLong() * MAX_MEDIA_SLICE_BYTES * BITS_PER_KB_MS) / bps
        val scaledRtt = (rtt * RTT_DEADLINE_SCALE_NUM / RTT_DEADLINE_SCALE_DEN) + RTT_DEADLINE_MARGIN_MS
        val baseActivity = maxOf(
            MEDIA_FRAME_DEADLINE_MS,
            if (rtt > 0L) scaledRtt else MEDIA_FRAME_DEADLINE_MS
        )
        val cap = if (frame.isKeyFrame) MAX_KEYFRAME_DEADLINE_MS else MAX_DELTA_FRAME_DEADLINE_MS
        return (baseActivity + expectedTxMs).coerceIn(MEDIA_FRAME_DEADLINE_MS, cap) to baseActivity
    }

    private fun expireOverdueFrames(nowMs: Long, feedback: MutableList<ByteArray>) {
        val expiredSeqs = partials.values
            .filter { frame ->
                val (totalDeadlineMs, activityGraceMs) = deadlineFor(frame)
                val age = nowMs - frame.createdAtMs
                val idleSinceSlice = nowMs - frame.lastActivityAtMs
                val stalledKey = frame.isKeyFrame &&
                    frame.totalFrags >= DUAL_PARITY_MIN_SLICES &&
                    idleSinceSlice >= activityGraceMs &&
                    age >= activityGraceMs
                age >= totalDeadlineMs || stalledKey
            }
            .map { it.frameSeq }
        if (expiredSeqs.isEmpty()) return
        expiredSinceDrain += expiredSeqs.size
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
        val cooldown = maxOf(MIN_PLI_COOLDOWN_MS, rttMsProvider() * PLI_RTT_MULTIPLIER)
        if (lastPliAtMs != 0L && nowMs - lastPliAtMs < cooldown) return null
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
