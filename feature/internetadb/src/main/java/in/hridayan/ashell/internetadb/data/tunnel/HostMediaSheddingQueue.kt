package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.media.MAX_MEDIA_SLICE_BYTES
import `in`.hridayan.ashell.core.common.domain.media.MediaDatagramMessage
import `in`.hridayan.ashell.core.common.domain.media.MediaSliceCodec
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val DEFAULT_MAX_QUEUED_DELTA_AGE_MS = 135L
private const val RECENT_FRAME_CACHE_SIZE = 8
private const val DEFAULT_SYNC_REQUEST_COOLDOWN_MS = 240L
private const val DEFAULT_MAX_PENDING_BEFORE_SHED = 1
private const val SLICE_BITS_PER_MASK = 32
private const val EPOCH_KEY_SHIFT_BITS = 32
private const val UINT32_MASK = 0xFFFF_FFFFL

internal data class QueuedMediaFrame(
    val epoch: Int,
    val frameSeq: Int,
    val isKeyFrame: Boolean,
    val framedScrcpyBytes: ByteArray,
    val enqueuedAtMs: Long
)

/**
 * Host-side video frame pacing queue that sheds stale delta P-frames when the uplink or socket
 * backs up, triggers an immediate sync IDR frame upon shedding or peer PLI, and retains a brief
 * ring of fragmented frames so UDP single-slice NACKs recover in half an RTT.
 */
internal class HostMediaSheddingQueue(
    private val streamId: Int,
    private val isPathCongested: () -> Boolean,
    private val onRequestSyncFrame: () -> Unit,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val maxPendingBeforeShed: Int = DEFAULT_MAX_PENDING_BEFORE_SHED,
    private val maxQueuedDeltaAgeMs: Long = DEFAULT_MAX_QUEUED_DELTA_AGE_MS,
    private val syncRequestCooldownMs: Long = DEFAULT_SYNC_REQUEST_COOLDOWN_MS
) {
    private val lock = Any()
    private val pending = ArrayDeque<QueuedMediaFrame>()
    private val recentSlices = object : LinkedHashMap<Long, List<ByteArray>>(RECENT_FRAME_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<ByteArray>>?): Boolean =
            size > RECENT_FRAME_CACHE_SIZE
    }

    private var activeEpoch: Int = 0
    private var nextSeqInEpoch: Int = 0
    private var awaitingCleanIdr: Boolean = false
    private var lastSyncRequestAtMs: Long = 0L
    private val shedFrameCount = AtomicInteger(0)
    private val activeKeyFrameTx = AtomicBoolean(false)

    fun setActiveKeyFrameTx(active: Boolean) {
        activeKeyFrameTx.set(active)
    }

    fun drainShedCount(): Int = shedFrameCount.getAndSet(0)

    fun advanceEpoch(): Int = synchronized(lock) {
        activeEpoch++
        nextSeqInEpoch = 0
        awaitingCleanIdr = false
        pending.clear()
        recentSlices.clear()
        activeEpoch
    }

    /** Enqueues a discrete encoded scrcpy frame, shedding overdue delta frames when behind. */
    fun enqueue(isKeyFrame: Boolean, framedScrcpyBytes: ByteArray): Boolean = synchronized(lock) {
        val nowMs = clockMs()
        if (isKeyFrame) {
            shedFrameCount.addAndGet(pending.count { !it.isKeyFrame })
            pending.clear()
            awaitingCleanIdr = false
            addFrameLocked(isKeyFrame = true, framedScrcpyBytes, nowMs)
            return true
        }
        val staleHead = !activeKeyFrameTx.get() &&
            pending.firstOrNull()?.let { nowMs - it.enqueuedAtMs >= maxQueuedDeltaAgeMs } == true
        val congested = isPathCongested() && pending.size >= maxPendingBeforeShed
        if (awaitingCleanIdr || staleHead || congested) {
            shedFrameCount.incrementAndGet()
            shedDeltaFramesLocked(nowMs)
            return false
        }
        addFrameLocked(isKeyFrame = false, framedScrcpyBytes, nowMs)
        return true
    }

    fun pollNextLockedOrNull(): QueuedMediaFrame? = synchronized(lock) {
        val nowMs = clockMs()
        while (pending.isNotEmpty()) {
            val head = pending.first()
            val expired = !head.isKeyFrame && !activeKeyFrameTx.get() &&
                nowMs - head.enqueuedAtMs >= maxQueuedDeltaAgeMs
            if (!expired) return@synchronized pending.removeFirst()
            pending.removeFirst()
            shedFrameCount.incrementAndGet()
            markShedAndRequestIdrLocked(nowMs)
        }
        null
    }

    fun sliceWithParity(frame: QueuedMediaFrame): List<ByteArray> {
        val dataSlices = sliceAndRemember(frame)
        val parities = MediaSliceCodec.buildXorParityPackets(
            streamId = streamId,
            epoch = frame.epoch,
            isKeyFrame = frame.isKeyFrame,
            frameSeq = frame.frameSeq,
            rawFrameBytes = frame.framedScrcpyBytes
        )
        return if (parities.isEmpty()) dataSlices else dataSlices + parities
    }

    fun sliceAndRemember(frame: QueuedMediaFrame): List<ByteArray> {
        val bytes = frame.framedScrcpyBytes
        val total = maxOf(1, (bytes.size + MAX_MEDIA_SLICE_BYTES - 1) / MAX_MEDIA_SLICE_BYTES)
        val sentAtMs = (clockMs() and UINT32_MASK).toInt()
        val slices = ArrayList<ByteArray>(total)
        for (idx in 0 until total) {
            val start = idx * MAX_MEDIA_SLICE_BYTES
            val end = minOf(bytes.size, start + MAX_MEDIA_SLICE_BYTES)
            val slice = MediaDatagramMessage.Slice(
                streamId = streamId,
                epoch = frame.epoch,
                isKeyFrame = frame.isKeyFrame,
                frameSeq = frame.frameSeq,
                fragIdx = idx,
                fragTotal = total,
                payload = bytes.copyOfRange(start, end),
                sentAtMs = sentAtMs
            )
            slices += MediaSliceCodec.encodeSlice(slice)
        }
        synchronized(lock) {
            recentSlices[frameCacheKey(frame.epoch, frame.frameSeq)] = slices
        }
        return slices
    }

    fun slicesForNack(epoch: Int, frameSeq: Int, missingMask: Int): List<ByteArray> = synchronized(lock) {
        val cached = recentSlices[frameCacheKey(epoch, frameSeq)] ?: return emptyList()
        if (missingMask == 0) return cached
        val result = mutableListOf<ByteArray>()
        for (i in 0 until minOf(cached.size, SLICE_BITS_PER_MASK)) {
            if ((missingMask and (1 shl i)) != 0) result += cached[i]
        }
        result
    }

    fun onPeerPliReceived(): Unit = synchronized(lock) {
        markShedAndRequestIdrLocked(clockMs())
    }

    private fun addFrameLocked(isKeyFrame: Boolean, bytes: ByteArray, nowMs: Long) {
        pending.addLast(
            QueuedMediaFrame(
                epoch = activeEpoch,
                frameSeq = ++nextSeqInEpoch,
                isKeyFrame = isKeyFrame,
                framedScrcpyBytes = bytes,
                enqueuedAtMs = nowMs
            )
        )
    }

    private fun shedDeltaFramesLocked(nowMs: Long) {
        val dropped = pending.count { !it.isKeyFrame }
        if (dropped > 0) shedFrameCount.addAndGet(dropped)
        pending.removeAll { !it.isKeyFrame }
        markShedAndRequestIdrLocked(nowMs)
    }

    private fun markShedAndRequestIdrLocked(nowMs: Long) {
        awaitingCleanIdr = true
        if (nowMs - lastSyncRequestAtMs >= syncRequestCooldownMs) {
            lastSyncRequestAtMs = nowMs
            onRequestSyncFrame()
        }
    }

    private fun frameCacheKey(epoch: Int, seq: Int): Long =
        (epoch.toLong() shl EPOCH_KEY_SHIFT_BITS) or (seq.toLong() and UINT32_MASK)
}
