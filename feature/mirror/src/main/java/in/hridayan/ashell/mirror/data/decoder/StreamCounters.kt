package `in`.hridayan.ashell.mirror.data.decoder

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val BITS_PER_BYTE = 8
private const val MICROS_PER_MILLI = 1_000L
private const val NANOS_PER_MILLI = 1_000_000L
private const val WARMUP_FRAMES = 2
private const val OFFSET_WINDOW_SIZE = 40
private const val RISING_OFFSET_TOLERANCE_MS = 10L
private const val OFFSET_STEP_DIVISOR = 2L
private const val MAX_OFFSET_RISE_MS = 50L

/**
 * Running totals for the stream statistics. The reader and decoder threads write them, and a
 * sampler drains them once a second, so each [StreamStats] covers exactly one interval.
 */
class StreamCounters(
    private val clockMs: () -> Long = { System.nanoTime() / NANOS_PER_MILLI }
) {

    private val rendered = AtomicInteger()
    private val dropped = AtomicInteger()
    private val bytes = AtomicLong()
    private val peakQueueDelayMs = AtomicLong()
    private val delayLock = Any()
    private val offsetWindow = ArrayDeque<Long>(OFFSET_WINDOW_SIZE)
    private var baseOffsetMs: Long = Long.MAX_VALUE
    private var lastPtsMicros: Long = 0L
    private var seenSinceReset: Int = 0

    fun onRendered() {
        rendered.incrementAndGet()
    }

    fun onDropped() {
        dropped.incrementAndGet()
    }

    fun onReceived(byteCount: Int) {
        bytes.addAndGet(byteCount.toLong())
    }

    fun onSessionStarted() = synchronized(delayLock) {
        baseOffsetMs = Long.MAX_VALUE
        lastPtsMicros = 0L
        seenSinceReset = 0
        offsetWindow.clear()
        peakQueueDelayMs.set(0L)
    }

    /**
     * Tracks one-way queuing excess (`arrivalMs - ptsMs` minus non-rising baseline offset) so
     * standing TCP/UDP backlogs register immediately even on idle/static displays or Wi-Fi links.
     */
    fun onPacketArrival(isConfig: Boolean, ptsMicros: Long) {
        if (isConfig || ptsMicros <= 0L) return
        val sampleOffset = clockMs() - (ptsMicros / MICROS_PER_MILLI)
        val excess = synchronized(delayLock) {
            if (ptsMicros <= lastPtsMicros) return
            lastPtsMicros = ptsMicros
            if (++seenSinceReset <= WARMUP_FRAMES) return
            if (offsetWindow.size >= OFFSET_WINDOW_SIZE) offsetWindow.removeFirst()
            offsetWindow.addLast(sampleOffset)
            if (baseOffsetMs == Long.MAX_VALUE || sampleOffset < baseOffsetMs) {
                baseOffsetMs = sampleOffset
            } else if (offsetWindow.size >= OFFSET_WINDOW_SIZE) {
                advanceBaseIfStableLocked()
            }
            maxOf(0L, sampleOffset - baseOffsetMs)
        }
        recordPeakDelay(excess)
    }

    private fun advanceBaseIfStableLocked() {
        val half = OFFSET_WINDOW_SIZE / 2
        val olderMin = offsetWindow.take(half).minOrNull() ?: return
        val recentMin = offsetWindow.drop(half).minOrNull() ?: return
        if (recentMin > olderMin + RISING_OFFSET_TOLERANCE_MS) return
        val rise = minOf(olderMin, recentMin) - baseOffsetMs
        if (rise > 0L) {
            baseOffsetMs += (rise / OFFSET_STEP_DIVISOR).coerceIn(1L, MAX_OFFSET_RISE_MS)
        }
    }

    private fun recordPeakDelay(sampleMs: Long) {
        while (true) {
            val prev = peakQueueDelayMs.get()
            if (sampleMs <= prev) return
            if (peakQueueDelayMs.compareAndSet(prev, sampleMs)) return
        }
    }

    fun drain(externalQueueDelayMs: Long = 0L): StreamStats = StreamStats(
        framesRendered = rendered.getAndSet(0),
        framesDropped = dropped.getAndSet(0),
        bitsPerSecond = bytes.getAndSet(0) * BITS_PER_BYTE,
        queueDelayMs = maxOf(externalQueueDelayMs, peakQueueDelayMs.getAndSet(0L))
    )
}
