package `in`.hridayan.ashell.mirror.data.audio

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioStreamEvent
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.domain.protocol.AudioStreamParser
import java.io.IOException

private const val TAG = "MirrorAudioReader"

/**
 * Drains the audio socket until the session ends. Even when audio is disabled by the target or
 * local decoding fails, this reader keeps draining bytes until EOF so scrcpy-server never hits a
 * broken pipe and tears down video or control.
 */
internal class AudioStreamReader(
    private val player: AudioPlayer,
    private val appLogger: AppLogger,
    private val onStatus: (AudioStatus) -> Unit
) {

    private var drainingOnly = false

    suspend fun read(audio: AdbDuplexStream) {
        val parser = AudioStreamParser()
        try {
            while (true) {
                val chunk = audio.read()
                if (drainingOnly) continue
                feedChunk(parser, chunk)
            }
        } catch (_: IOException) {
        } finally {
            player.release()
        }
    }

    private fun feedChunk(parser: AudioStreamParser, chunk: ByteArray) {
        try {
            parser.feed(chunk).forEach(::handleEvent)
        } catch (e: AudioStreamParser.ProtocolException) {
            appLogger.w(TAG, "Audio stream protocol error; continuing video only", e)
            drainingOnly = true
            player.release()
            onStatus(AudioStatus.Unavailable(AudioUnavailableReason.DECODER_UNAVAILABLE))
        }
    }

    private fun handleEvent(event: AudioStreamEvent) {
        when (event) {
            is AudioStreamEvent.Codec -> {
                if (!player.onCodec(event.codec)) drainingOnly = true
            }

            is AudioStreamEvent.Disabled -> {
                drainingOnly = true
                player.release()
                val reason = if (event.isError) {
                    AudioUnavailableReason.ENCODER_FAILED
                } else {
                    AudioUnavailableReason.DISABLED_BY_DEVICE
                }
                onStatus(AudioStatus.Unavailable(reason))
            }

            is AudioStreamEvent.Packet -> player.onPacket(event.packet)
        }
    }
}
