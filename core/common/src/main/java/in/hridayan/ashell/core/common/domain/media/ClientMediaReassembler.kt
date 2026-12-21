package `in`.hridayan.ashell.core.common.domain.media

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
private const val FEEDBACK_INTERVAL_MS = 100L
private const val OFFSET_WINDOW_SIZE = 40
private const val OFFSET_RISE_TOLERANCE_MS = 10L
private const val MAX_BASE_OFFSET_STEP_MS = 50L
private const val TRANSIENT_PFRAME_EXPIRE_TOLERANCE = 2
private const val BITS_PER_SEC_MILLI = 8_000L
private const val PER_MILLE_SCALE = 1_000

data class ReassemblyOutcome(
    val readyFrames: List<ByteArray> = emptyList(),
    val outgoingFeedback: List<ByteArray> = emptyList(),
    val readyEpoch: Int = 0
)

/**
 * Shared frame reassembler for UDP media slices (`InternetAdb` and `WifiAdb` LAN UDP).
 *
 * Emits selective fragment NACKs, recovers single/dual slice losses via XOR parity, tracks
 * 100 ms one-way queuing delay + loss feedback, and prevents transient single-P-frame freezes.
 */
class ClientMediaReassembler(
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
    private var consecutiveExpiredDeltas: Int = 0
    private val clockOffsetWindow = ArrayDeque<Long>(OFFSET_WINDOW_SIZE)
    private var minClockOffsetMs: Long = Long.MAX_VALUE
    private var rxBytesInWindow: Long = 0L
    private var rxSlicesInWindow: Int = 0
    private var nackSlicesInWindow: Int = 0
    private var expiredInWindow: Int = 0
    private var peakOneWayDelayInWindowMs: Long = 0L
    private var lastFeedbackAtMs: Long = 0L

    @Synchronized
    fun drainTelemetrySnapshot(): Pair<Int, Long> {
        val snapshot = expiredSinceDrain to peakQueueDelaySinceDrainMs
        expiredSinceDrain = 0
        peakQueueDelaySinceDrainMs = 0L
        return snapshot
    }

    @Synchronized
    fun maybeDrainMediaFeedback(): ByteArray? {
        val nowMs = clockMs()
        if (lastFeedbackAtMs == 0L) {
            lastFeedbackAtMs = nowMs
            return null
        }
        val elapsedMs = nowMs - lastFeedbackAtMs
        if (elapsedMs < FEEDBACK_INTERVAL_MS) return null
        if (rxSlicesInWindow == 0 && expiredInWindow == 0) return null

        val receivedBps = ((rxBytesInWindow * BITS_PER_SEC_MILLI) / elapsedMs)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        val totalExpected = rxSlicesInWindow + nackSlicesInWindow
        val lossPerMille = if (totalExpected <= 0) {
            0
        } else {
            ((nackSlicesInWindow * PER_MILLE_SCALE) / totalExpected).coerceIn(0, PER_MILLE_SCALE)
        }
        val msg = MediaDatagramMessage.MediaFeedback(
            streamId = streamId,
            epoch = activeEpoch,
            receivedBps = receivedBps,
            queueDelayDeltaMs = peakOneWayDelayInWindowMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            lossPerMille = lossPerMille,
            expiredFrames = expiredInWindow
        )
        rxBytesInWindow = 0L
        rxSlicesInWindow = 0
        nackSlicesInWindow = 0
        expiredInWindow = 0
        peakOneWayDelayInWindowMs = 0L
        lastFeedbackAtMs = nowMs
        return MediaSliceCodec.encodeMediaFeedback(msg)
    }

    @Synchronized
    fun onNewSessionEpoch(epoch: Int) {
        if (epoch <= activeEpoch) return
        activeEpoch = epoch
        lastDeliveredSeq = 0
        awaitingCleanIdr = false
        consecutiveExpiredDeltas = 0
        minClockOffsetMs = Long.MAX_VALUE
        clockOffsetWindow.clear()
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
        if (frame.insert(slice.fragIdx, slice.payload, nowMs)) {
            rxBytesInWindow += slice.payload.size + MEDIA_SLICE_HEADER_BYTES
            rxSlicesInWindow++
            recordOneWayDelaySample(slice.sentAtMs, nowMs)
        }
        frame.tryXorRecover(nowMs)

        if (!frame.isComplete()) {
            maybeEmitNack(frame, nowMs)?.let { nackWire ->
                nackSlicesInWindow++
                feedback.add(nackWire)
            }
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
            consecutiveExpiredDeltas = 0
            lastDeliveredSeq = completedIdrSeq
            ready += idr.assemble()
        }
        var next = if (awaitingCleanIdr) null else partials[lastDeliveredSeq + 1]
        while (next != null && next.isComplete()) {
            partials.remove(next.frameSeq)
            peakQueueDelaySinceDrainMs = maxOf(peakQueueDelaySinceDrainMs, nowMs - next.createdAtMs)
            consecutiveExpiredDeltas = 0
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
        val anyKeyExpired = expiredSeqs.any { partials[it]?.isKeyFrame == true }
        val maxExpiredSeq = expiredSeqs.maxOrNull() ?: lastDeliveredSeq
        expiredSinceDrain += expiredSeqs.size
        expiredInWindow += expiredSeqs.size
        expiredSeqs.forEach(partials::remove)
        if (!anyKeyExpired && maxExpiredSeq > lastDeliveredSeq) {
            lastDeliveredSeq = maxExpiredSeq
        }
        consecutiveExpiredDeltas = if (anyKeyExpired) 0 else consecutiveExpiredDeltas + expiredSeqs.size
        val needsPliLock = anyKeyExpired || consecutiveExpiredDeltas >= TRANSIENT_PFRAME_EXPIRE_TOLERANCE
        if (needsPliLock) {
            val pli = emitPliIfDue(nowMs)
            if (anyKeyExpired || pli != null) {
                awaitingCleanIdr = true
                consecutiveExpiredDeltas = 0
                pli?.let(feedback::add)
            }
        }
    }

    private fun recordOneWayDelaySample(sentAtMs: Int, nowMs: Long) {
        if (sentAtMs == 0) return
        val sampleOffset = (nowMs.toInt() - sentAtMs).toLong()
        if (clockOffsetWindow.size >= OFFSET_WINDOW_SIZE) clockOffsetWindow.removeFirst()
        clockOffsetWindow.addLast(sampleOffset)
        if (minClockOffsetMs == Long.MAX_VALUE || sampleOffset < minClockOffsetMs) {
            minClockOffsetMs = sampleOffset
        } else if (clockOffsetWindow.size >= OFFSET_WINDOW_SIZE) {
            val half = OFFSET_WINDOW_SIZE / 2
            val olderMin = clockOffsetWindow.take(half).minOrNull()
            val recentMin = clockOffsetWindow.drop(half).minOrNull()
            if (olderMin != null && recentMin != null && recentMin <= olderMin + OFFSET_RISE_TOLERANCE_MS) {
                val rise = minOf(olderMin, recentMin) - minClockOffsetMs
                if (rise > 0L) {
                    minClockOffsetMs += (rise / 2L).coerceIn(1L, MAX_BASE_OFFSET_STEP_MS)
                }
            }
        }
        val excessMs = maxOf(0L, sampleOffset - minClockOffsetMs)
        peakOneWayDelayInWindowMs = maxOf(peakOneWayDelayInWindowMs, excessMs)
        peakQueueDelaySinceDrainMs = maxOf(peakQueueDelaySinceDrainMs, excessMs)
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
