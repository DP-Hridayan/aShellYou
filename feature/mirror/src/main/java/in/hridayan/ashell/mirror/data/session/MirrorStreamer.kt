package `in`.hridayan.ashell.mirror.data.session

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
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
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import `in`.hridayan.ashell.mirror.domain.model.VideoOutput
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import `in`.hridayan.ashell.mirror.domain.quality.AdaptiveBitrateController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

private const val STATS_INTERVAL_MS = 1_000L
private const val LOCAL_MAX_PENDING_PACKETS = 12
private const val INTERNET_MAX_PENDING_PACKETS = 20
private const val LOCAL_KEYFRAME_INTERVAL_MS = 1_000L
private const val INTERNET_KEYFRAME_INTERVAL_MS = 1_000L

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
        onDeviceName: (String) -> Unit,
        onSession: (VideoSize) -> Unit,
        onAudioStatus: (AudioStatus) -> Unit,
        onStats: (StreamStats) -> Unit,
        initialBitRate: Int = 0
    ): MirrorError? = coroutineScope {
        val decoderError = AtomicReference<Throwable?>(null)
        val counters = StreamCounters()
        val activeRenderer = createRenderer(transport, decoderError, counters)
        val reader = VideoStreamReader(activeRenderer, decoderError, onDeviceName, onSession)
        val abr = if (transport == ExternalDeviceTransport.INTERNET_ADB && initialBitRate > 0) {
            AdaptiveBitrateController(initialBitRate = initialBitRate, maxBitRate = initialBitRate)
        } else {
            null
        }

        renderer = activeRenderer
        activeRenderer.setSurface(videoOutput.surfaceOrNull())
        val control = launch { controlLink.pump(sockets.control) }
        val audioJob = launchAudio(transport, sockets.audio, onAudioStatus)
        val sampler = launchStats(counters, abr, onStats)

        try {
            withContext(ioDispatcher) { reader.read(sockets.video) }
        } finally {
            audioJob?.cancel()
            control.cancel()
            sampler.cancel()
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

    private fun CoroutineScope.launchStats(
        counters: StreamCounters,
        abr: AdaptiveBitrateController?,
        onStats: (StreamStats) -> Unit
    ): Job =
        launch {
            while (isActive) {
                delay(STATS_INTERVAL_MS)
                val sample = counters.drain()
                onStats(sample)
                if (abr != null) {
                    val rttMs = (InternetAdbConnection.currentState as? InternetAdbState.Connected)?.rttMs ?: 0L
                    abr.onSample(sample, rttMs)?.let { targetBitRate ->
                        send(ControlMessage.SetVideoBitrate(targetBitRate))
                    }
                }
            }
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
