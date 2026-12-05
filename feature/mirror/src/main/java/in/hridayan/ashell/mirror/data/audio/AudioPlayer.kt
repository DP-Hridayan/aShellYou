package `in`.hridayan.ashell.mirror.data.audio

import android.content.Context
import android.media.MediaCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.mirror.data.decoder.DecoderSupport
import `in`.hridayan.ashell.mirror.domain.audio.AudioBufferProfile
import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.domain.model.MediaPacket
import java.io.IOException
import javax.inject.Inject

private const val TAG = "MirrorAudioPlayer"

class AudioOutputFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val appLogger: AppLogger
) {
    internal fun create(
        transport: ExternalDeviceTransport,
        onStatus: (AudioStatus) -> Unit
    ): AudioPlayer = AudioPlayer(
        context = context,
        appLogger = appLogger,
        bufferProfile = AudioBufferProfile.forTransport(transport),
        onStatus = onStatus
    )
}

/**
 * Coordinates the session's audio decoder and `AudioTrackOutput`. Failures here degrade gracefully to
 * silent video-only playback without throwing so the scrcpy socket never breaks the video stream.
 */
internal class AudioPlayer(
    private val context: Context,
    private val appLogger: AppLogger,
    private val bufferProfile: AudioBufferProfile = AudioBufferProfile(),
    private val onStatus: (AudioStatus) -> Unit
) {

    private val lock = Any()
    private var activeCodec: AudioCodec? = null
    private var decoder: AudioDecoderInstance? = null
    private var trackOutput: AudioTrackOutput? = null
    private var disabled = false

    fun onCodec(codec: AudioCodec): Boolean = synchronized(lock) {
        val mimeType = codec.mimeType
        if (mimeType != null && !DecoderSupport.isSupported(mimeType)) {
            disabled = true
            onStatus(AudioStatus.Unavailable(AudioUnavailableReason.DECODER_UNAVAILABLE))
            return false
        }
        activeCodec = codec
        if (!codec.requiresDecoder && ensureTrackOutputLocked() != null) {
            onStatus(AudioStatus.Active(AudioCodec.RAW))
        }
        !disabled
    }

    fun onPacket(packet: MediaPacket) = synchronized(lock) {
        if (disabled) return@synchronized
        val codec = activeCodec ?: return@synchronized
        handlePacketLocked(codec, packet)
    }

    fun release() = synchronized(lock) {
        disabled = true
        releasePipelineLocked()
    }

    private fun handlePacketLocked(codec: AudioCodec, packet: MediaPacket) {
        when {
            !codec.requiresDecoder -> {
                if (!packet.isConfig) trackOutput?.pushPcm(packet.data, packet.data.size, packet.ptsMicros)
            }

            packet.isConfig -> startCompressedPipelineLocked(codec, packet.data)

            else -> {
                val activeDecoder = decoder ?: startCompressedPipelineLocked(codec, ByteArray(0))
                activeDecoder?.queue(packet)
            }
        }
    }

    private fun startCompressedPipelineLocked(codec: AudioCodec, configData: ByteArray): AudioDecoderInstance? {
        decoder?.release()
        decoder = null
        val output = ensureTrackOutputLocked() ?: return null
        val instance = createDecoderSafely(codec, configData, output)
        if (instance == null) {
            failLocallyLocked(AudioUnavailableReason.DECODER_UNAVAILABLE)
            return null
        }
        decoder = instance
        onStatus(AudioStatus.Active(codec))
        return instance
    }

    private fun ensureTrackOutputLocked(): AudioTrackOutput? {
        trackOutput?.let { return it }
        return createTrackOutputSafely()?.also {
            it.start()
            trackOutput = it
        } ?: run {
            failLocallyLocked(AudioUnavailableReason.DECODER_UNAVAILABLE)
            null
        }
    }

    private fun createTrackOutputSafely(): AudioTrackOutput? = try {
        AudioTrackOutput(
            context = context,
            appLogger = appLogger,
            bufferProfile = bufferProfile
        ) { error ->
            appLogger.w(TAG, "AudioTrack runtime error", error)
            synchronized(lock) { failLocallyLocked(AudioUnavailableReason.DECODER_UNAVAILABLE) }
        }
    } catch (e: IllegalArgumentException) {
        appLogger.w(TAG, "Invalid AudioTrack configuration", e)
        null
    } catch (e: IllegalStateException) {
        appLogger.w(TAG, "AudioTrack failed to start", e)
        null
    } catch (e: UnsupportedOperationException) {
        appLogger.w(TAG, "AudioTrack unsupported on this device", e)
        null
    }

    private fun createDecoderSafely(
        codec: AudioCodec,
        configData: ByteArray,
        output: AudioTrackOutput
    ): AudioDecoderInstance? = try {
        AudioDecoderInstance(
            codec = codec,
            configData = configData,
            onDecodedPcm = output::pushPcm,
            onOutputFormat = output::updateFormat,
            onError = { error ->
                appLogger.w(TAG, "Audio decoder callback error", error)
                synchronized(lock) { failLocallyLocked(AudioUnavailableReason.DECODER_UNAVAILABLE) }
            }
        )
    } catch (e: IOException) {
        appLogger.w(TAG, "Failed to open audio decoder for $codec", e)
        null
    } catch (e: IllegalArgumentException) {
        appLogger.w(TAG, "Invalid format for audio decoder $codec", e)
        null
    } catch (e: MediaCodec.CodecException) {
        appLogger.w(TAG, "Codec exception configuring $codec", e)
        null
    }

    private fun failLocallyLocked(reason: AudioUnavailableReason) {
        if (disabled) return
        disabled = true
        releasePipelineLocked()
        onStatus(AudioStatus.Unavailable(reason))
    }

    private fun releasePipelineLocked() {
        decoder?.release()
        decoder = null
        trackOutput?.release()
        trackOutput = null
    }
}
