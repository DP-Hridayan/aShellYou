package `in`.hridayan.ashell.mirror.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.mirror.domain.audio.AudioBufferProfile
import `in`.hridayan.ashell.mirror.domain.audio.AudioDriftRegulator
import `in`.hridayan.ashell.mirror.domain.audio.AudioPullStatus
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

private const val TAG = "MirrorAudioTrack"
private const val THREAD_NAME = "MirrorAudioTrack"
private const val CHUNK_DURATION_MS = 10
private const val JOIN_TIMEOUT_MS = 250L
private const val MILLIS_PER_SECOND = 1_000
private const val DEFAULT_SAMPLE_RATE = 48_000
private const val DEFAULT_CHANNELS = 2
private const val BYTES_PER_SAMPLE = 2

/**
 * Plays regulated PCM audio on a dedicated urgent-audio thread with AudioFocus integration and
 * non-blocking socket feeding.
 */
internal class AudioTrackOutput(
    context: Context,
    private val appLogger: AppLogger,
    private val bufferProfile: AudioBufferProfile = AudioBufferProfile(),
    initialSampleRate: Int = DEFAULT_SAMPLE_RATE,
    initialChannels: Int = DEFAULT_CHANNELS,
    private val onTrackFailed: (Throwable) -> Unit
) {

    private val regulatorLock = Any()
    private val signalLock = ReentrantLock()
    private val dataSignal = signalLock.newCondition()

    private var sampleRate = initialSampleRate
    private var channels = initialChannels
    private var regulator = AudioDriftRegulator(
        sampleRate = sampleRate,
        channels = channels,
        profile = bufferProfile
    )
    private var track: AudioTrack = createAudioTrack(sampleRate, channels)
    private var chunkBytes = (sampleRate * CHUNK_DURATION_MS / MILLIS_PER_SECOND) * regulator.bytesPerFrame
    private var chunkBuffer = ByteArray(chunkBytes)

    @Volatile
    private var targetPlaybackRateHz = sampleRate
    private var appliedPlaybackRateHz = sampleRate

    @Volatile
    private var stopped = false
    private var playing = false
    private var pendingSinceMs = 0L

    private val focusController = AudioFocusController(context, mediaAttributes()) { volume ->
        runQuietly { track.setVolume(volume) }
    }
    private val worker = Thread(::runLoop, THREAD_NAME)

    fun start() {
        focusController.request()
        worker.start()
    }

    fun pushPcm(pcm: ByteArray, length: Int, ptsMicros: Long) {
        if (stopped || length <= 0) return
        val result = synchronized(regulatorLock) {
            if (pendingSinceMs == 0L && regulator.bufferedFrames == 0) {
                pendingSinceMs = System.currentTimeMillis()
            }
            regulator.push(pcm, length, ptsMicros)
        }
        targetPlaybackRateHz = result.playbackRateHz
        signalLock.withLock { dataSignal.signal() }
    }

    fun updateFormat(newSampleRate: Int, newChannels: Int) {
        if (stopped || (newSampleRate == sampleRate && newChannels == channels)) return
        synchronized(regulatorLock) {
            sampleRate = newSampleRate
            channels = newChannels
            regulator = AudioDriftRegulator(
                sampleRate = newSampleRate,
                channels = newChannels,
                profile = bufferProfile
            )
            chunkBytes = (newSampleRate * CHUNK_DURATION_MS / MILLIS_PER_SECOND) * regulator.bytesPerFrame
            chunkBuffer = ByteArray(chunkBytes)
            playing = false
            pendingSinceMs = 0L
            pauseFlushAndReleaseTrackLocked()
            track = createAudioTrack(newSampleRate, newChannels)
            targetPlaybackRateHz = newSampleRate
            appliedPlaybackRateHz = newSampleRate
        }
        signalLock.withLock { dataSignal.signal() }
    }

    fun release() {
        stopped = true
        signalLock.withLock { dataSignal.signalAll() }
        runQuietly { track.pause() }
        runQuietly { track.flush() }
        runQuietly { worker.join(JOIN_TIMEOUT_MS) }
        runQuietly { focusController.abandon() }
        runQuietly { track.release() }
    }

    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        try {
            while (!stopped) {
                when (pullNextChunk()) {
                    AudioPullStatus.WAITING_PREROLL -> awaitNextPacket()
                    AudioPullStatus.ENTERED_SILENCE -> onSilenceEntered()
                    AudioPullStatus.PLAYED -> writeChunkToTrack()
                }
            }
        } catch (e: IllegalStateException) {
            if (!stopped) onTrackFailed(e)
        }
    }

    private fun pullNextChunk(): AudioPullStatus = synchronized(regulatorLock) {
        val requestedFrames = chunkBytes / regulator.bytesPerFrame
        val waitedLongEnough = pendingSinceMs != 0L &&
            System.currentTimeMillis() - pendingSinceMs >= bufferProfile.prerollTimeoutMs
        val status = regulator.pull(chunkBuffer, requestedFrames, forceStart = waitedLongEnough)
        if (status == AudioPullStatus.PLAYED) pendingSinceMs = 0L
        status
    }

    private fun awaitNextPacket() {
        val waitMs = synchronized(regulatorLock) {
            if (regulator.bufferedFrames > 0) bufferProfile.prerollTimeoutMs else 0L
        }
        signalLock.withLock {
            if (stopped) return
            if (waitMs > 0L) {
                dataSignal.await(waitMs, TimeUnit.MILLISECONDS)
            } else {
                dataSignal.await()
            }
        }
    }

    private fun onSilenceEntered() {
        playing = false
        appliedPlaybackRateHz = sampleRate
        targetPlaybackRateHz = sampleRate
        runQuietly { track.pause() }
        runQuietly { track.flush() }
    }

    private fun writeChunkToTrack() {
        if (stopped) return
        if (!playing) {
            track.play()
            playing = true
        }
        val desiredRate = targetPlaybackRateHz
        if (desiredRate != appliedPlaybackRateHz) {
            runQuietly {
                track.setPlaybackRate(desiredRate)
                appliedPlaybackRateHz = desiredRate
            }
        }
        if (!focusController.hasFocus) chunkBuffer.fill(0, 0, chunkBytes)
        val written = track.write(chunkBuffer, 0, chunkBytes, AudioTrack.WRITE_BLOCKING)
        if (written < 0) appLogger.w(TAG, "AudioTrack write error code=$written")
    }

    private fun pauseFlushAndReleaseTrackLocked() {
        runQuietly { track.pause() }
        runQuietly { track.flush() }
        runQuietly { track.release() }
    }

    private fun createAudioTrack(rateHz: Int, channelCount: Int): AudioTrack {
        val channelMask = if (channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minSize = AudioTrack.getMinBufferSize(rateHz, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        val targetSize =
            (rateHz * bufferProfile.outputBufferMs / MILLIS_PER_SECOND) * (channelCount * BYTES_PER_SAMPLE)
        val bufferSize = maxOf(minSize.coerceAtLeast(targetSize), targetSize)
        val format = AudioFormat.Builder()
            .setSampleRate(rateHz)
            .setChannelMask(channelMask)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        val performanceMode = if (bufferProfile.lowLatencyMode) {
            AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
        } else {
            AudioTrack.PERFORMANCE_MODE_NONE
        }
        return AudioTrack.Builder()
            .setAudioAttributes(mediaAttributes())
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(performanceMode)
            .build()
    }

    private fun mediaAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
}
