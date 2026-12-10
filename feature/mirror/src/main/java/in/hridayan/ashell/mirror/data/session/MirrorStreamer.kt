package `in`.hridayan.ashell.mirror.data.session

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.MediaTelemetryProvider
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.mirror.data.audio.AudioOutputFactory
import `in`.hridayan.ashell.mirror.data.audio.AudioStreamReader
import `in`.hridayan.ashell.mirror.data.connection.ScrcpySockets
import `in`.hridayan.ashell.mirror.data.control.ControlLink
import `in`.hridayan.ashell.mirror.data.decoder.StreamCounters
import `in`.hridayan.ashell.mirror.data.decoder.SurfaceVideoOutput
import `in`.hridayan.ashell.mirror.data.decoder.VideoRenderer
import `in`.hridayan.ashell.mirror.data.decoder.VideoStreamReader
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.LiveVideoProfile
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import `in`.hridayan.ashell.mirror.domain.model.VideoOutput
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import `in`.hridayan.ashell.mirror.domain.quality.AdaptiveBitrateController
import `in`.hridayan.ashell.mirror.domain.quality.JointQualityLadder
import `in`.hridayan.ashell.mirror.domain.quality.ManualLinkStruggleDetector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds

private const val STATS_INTERVAL_MS = 1_000L
private const val INITIAL_SAFE_START_DELAY_MS = 150L
private const val INTERNET_WAN_SAFE_START_BPS = 950_000
private const val HIGH_RTT_WAN_START_THRESHOLD_MS = 100L
private const val WIFI_ABR_MIN_BITRATE_BPS = 320_000
private const val INTERNET_ABR_MIN_BITRATE_BPS = 120_000
private const val LOCAL_MAX_PENDING_PACKETS = 12
private const val INTERNET_MAX_PENDING_PACKETS = 14
private const val LOCAL_KEYFRAME_INTERVAL_MS = 250L
private const val INTERNET_KEYFRAME_INTERVAL_MS = 450L

/**
 * Moves video and optional audio from the device and input from the screen to the device, for one
 * connected session at a time.
 *
 * The render target can come and go independently of the session, for example while the activity
 * is recreated, so it is remembered here and handed to each session's renderer.
 */
class MirrorStreamer(
    private val ioDispatcher: CoroutineDispatcher,
    private val audioOutputFactory: AudioOutputFactory,
    private val appLogger: AppLogger
) {

    private val controlLink = ControlLink(ioDispatcher)

    @Volatile
    private var renderer: VideoRenderer? = null

    @Volatile
    private var videoOutput: VideoOutput? = null

    fun send(message: ControlMessage) = controlLink.send(message)

    /** Stops forwarding input for the rest of the session, after the device refused injection. */
    fun disableInput() {
        controlLink.isAccepting = false
    }

    fun setVideoOutput(output: VideoOutput?) {
        videoOutput = output
        renderer?.setSurface(output.surfaceOrNull())
    }

    /**
     * Streams until the video socket closes or this side fails.
     *
     * @param onStats called once a second with the last second's statistics.
     * @return an error raised on this side, or null when the device closed the stream.
     */
    suspend fun stream(
        transport: ExternalDeviceTransport,
        sockets: ScrcpySockets,
        options: MirrorOptions,
        callbacks: StreamCallbacks
    ): MirrorError? = coroutineScope {
        val decoderError = AtomicReference<Throwable?>(null)
        val counters = StreamCounters()
        val activeRenderer = createRenderer(transport, decoderError, counters)
        val reader = VideoStreamReader(activeRenderer, decoderError, callbacks.onDeviceName, callbacks.onSession)
        val telemetryProvider = sockets.video as? MediaTelemetryProvider
        val driver = createQualityDriver(transport, options, callbacks) { nextBitRate ->
            telemetryProvider?.updateTargetBitRateHint(nextBitRate)
        }

        renderer = activeRenderer
        activeRenderer.setSurface(videoOutput.surfaceOrNull())
        val control = launch { controlLink.pump(sockets.control) }
        val audioJob = launchAudio(transport, sockets.audio, callbacks.onAudioStatus)
        val sampler = launchStats(transport, counters, telemetryProvider, driver, callbacks.onStats)

        try {
            withContext(ioDispatcher) { reader.read(sockets.video) }
        } finally {
            audioJob?.cancel()
            control.cancel()
            sampler.cancel()
            callbacks.onLiveProfileChanged(null)
            renderer = null
            activeRenderer.release()
        }
    }

    private fun CoroutineScope.launchAudio(
        transport: ExternalDeviceTransport,
        audioStream: AdbDuplexStream?,
        onAudioStatus: (AudioStatus) -> Unit
    ): Job? {
        if (audioStream == null) {
            onAudioStatus(AudioStatus.Off)
            return null
        }
        onAudioStatus(AudioStatus.Starting)
        val player = audioOutputFactory.create(transport, onAudioStatus)
        val audioReader = AudioStreamReader(player, appLogger, onAudioStatus)
        return launch(ioDispatcher) { audioReader.read(audioStream) }
    }

    private fun createQualityDriver(
        transport: ExternalDeviceTransport,
        options: MirrorOptions,
        callbacks: StreamCallbacks,
        onBitRateHint: (Int) -> Unit
    ): SessionQualityDriver? {
        if (transport == ExternalDeviceTransport.OTG) return null
        if (!options.isAdaptive) {
            return ManualStruggleDriver(callbacks.onManualLinkStruggling)
        }
        val rttMs = currentPeerRttMs(transport)
        val isHighLatencyWan = transport == ExternalDeviceTransport.INTERNET_ADB &&
            rttMs > HIGH_RTT_WAN_START_THRESHOLD_MS
        val startBps = if (isHighLatencyWan) {
            minOf(options.videoBitRate, INTERNET_WAN_SAFE_START_BPS)
        } else {
            options.videoBitRate
        }
        val minBps = if (transport == ExternalDeviceTransport.INTERNET_ADB) {
            INTERNET_ABR_MIN_BITRATE_BPS
        } else {
            WIFI_ABR_MIN_BITRATE_BPS
        }
        onBitRateHint(startBps)
        val driver = AutoQualityDriver(options, startBps, minBps, callbacks.onLiveProfileChanged, onBitRateHint, ::send)
        callbacks.onLiveProfileChanged(driver.initialProfile)
        return driver
    }

    private fun CoroutineScope.launchStats(
        transport: ExternalDeviceTransport,
        counters: StreamCounters,
        telemetryProvider: MediaTelemetryProvider?,
        driver: SessionQualityDriver?,
        onStats: (StreamStats) -> Unit
    ): Job =
        launch {
            if (driver is AutoQualityDriver) driver.applyInitialAdjustmentIfNeeded()
            while (isActive) {
                delay(STATS_INTERVAL_MS.milliseconds)
                val upstream = telemetryProvider?.drainTelemetry()
                val raw = counters.drain(externalQueueDelayMs = upstream?.queueDelayMs ?: 0L)
                val sample = if (upstream != null && upstream.transportDroppedFrames > 0) {
                    raw.copy(framesDropped = raw.framesDropped + upstream.transportDroppedFrames)
                } else {
                    raw
                }
                onStats(sample)
                driver?.onSample(sample, currentPeerRttMs(transport))
            }
        }

    private fun currentPeerRttMs(transport: ExternalDeviceTransport): Long =
        if (transport == ExternalDeviceTransport.INTERNET_ADB) {
            (InternetAdbConnection.currentState as? InternetAdbState.Connected)?.rttMs ?: 0L
        } else {
            0L
        }

    private fun createRenderer(
        transport: ExternalDeviceTransport,
        decoderError: AtomicReference<Throwable?>,
        counters: StreamCounters
    ): VideoRenderer {
        val isInternet = transport == ExternalDeviceTransport.INTERNET_ADB
        return VideoRenderer(
            onKeyFrameNeeded = { send(ControlMessage.ResetVideo) },
            onDecoderError = decoderError::set,
            counters = counters,
            maxPendingPackets = if (isInternet) INTERNET_MAX_PENDING_PACKETS else LOCAL_MAX_PENDING_PACKETS,
            keyFrameRequestIntervalMs = if (isInternet) INTERNET_KEYFRAME_INTERVAL_MS else LOCAL_KEYFRAME_INTERVAL_MS,
            onSyncFrameNeeded = { send(ControlMessage.RequestSyncFrame) }
        )
    }

    private fun VideoOutput?.surfaceOrNull() = (this as? SurfaceVideoOutput)?.surface
}

/** Event sinks for a single [MirrorStreamer.stream] session. */
data class StreamCallbacks(
    val onDeviceName: (String) -> Unit,
    val onSession: (VideoSize) -> Unit,
    val onAudioStatus: (AudioStatus) -> Unit,
    val onStats: (StreamStats) -> Unit,
    val onLiveProfileChanged: (LiveVideoProfile?) -> Unit = {},
    val onManualLinkStruggling: () -> Unit = {}
)

private interface SessionQualityDriver {
    fun onSample(stats: StreamStats, rttMs: Long)
}

private class ManualStruggleDriver(
    private val onStruggling: () -> Unit
) : SessionQualityDriver {
    private val detector = ManualLinkStruggleDetector()

    override fun onSample(stats: StreamStats, rttMs: Long) {
        if (detector.onSample(stats, rttMs)) onStruggling()
    }
}

private class AutoQualityDriver(
    private val baseOptions: MirrorOptions,
    startBitRate: Int,
    minBitRate: Int,
    private val onLiveProfileChanged: (LiveVideoProfile?) -> Unit,
    private val onBitRateHint: (Int) -> Unit,
    private val sendControl: (ControlMessage) -> Unit
) : SessionQualityDriver {
    private val abr = AdaptiveBitrateController(
        initialBitRate = startBitRate,
        maxBitRate = baseOptions.videoBitRate,
        minBitRate = minOf(minBitRate, baseOptions.videoBitRate)
    )
    private val ladder = JointQualityLadder(baseOptions, startBitRate)
    val initialProfile: LiveVideoProfile = ladder.activeProfile()
    private var sentSize: Int = baseOptions.maxSize
    private var sentFps: Int = baseOptions.maxFps

    suspend fun applyInitialAdjustmentIfNeeded() {
        val profile = initialProfile
        if (profile.bitRate >= baseOptions.videoBitRate &&
            profile.maxSize == sentSize &&
            profile.maxFps == sentFps
        ) {
            return
        }
        delay(INITIAL_SAFE_START_DELAY_MS.milliseconds)
        pushProfile(profile)
    }

    override fun onSample(stats: StreamStats, rttMs: Long) {
        val nextBitRate = abr.onSample(stats, rttMs) ?: return
        onBitRateHint(nextBitRate)
        val nextProfile = ladder.onBitRateTarget(nextBitRate) ?: return
        pushProfile(nextProfile)
    }

    private fun pushProfile(profile: LiveVideoProfile) {
        if (profile.maxSize != sentSize || profile.maxFps != sentFps) {
            sentSize = profile.maxSize
            sentFps = profile.maxFps
            sendControl(ControlMessage.SetVideoConstraints(profile.maxSize, profile.maxFps, profile.bitRate))
        } else {
            sendControl(ControlMessage.SetVideoBitrate(profile.bitRate))
        }
        onLiveProfileChanged(profile)
    }
}
