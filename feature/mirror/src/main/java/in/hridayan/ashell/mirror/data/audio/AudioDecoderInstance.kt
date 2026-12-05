package `in`.hridayan.ashell.mirror.data.audio

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.MediaPacket

private const val AUDIO_DECODER_THREAD_NAME = "MirrorAudioDecoder"
private const val MAX_PENDING_AUDIO_PACKETS = 32
private const val INITIAL_SCRATCH_BYTES = 8 * 1024
private const val REALTIME_PRIORITY = 0

/**
 * Decodes compressed audio packets (`Opus`, `AAC`, `FLAC`) asynchronously into 16-bit PCM frames.
 */
internal class AudioDecoderInstance(
    codec: AudioCodec,
    configData: ByteArray,
    private val onDecodedPcm: (ByteArray, Int, Long) -> Unit,
    private val onOutputFormat: (sampleRate: Int, channels: Int) -> Unit,
    private val onError: (Throwable) -> Unit
) {

    private val thread = HandlerThread(AUDIO_DECODER_THREAD_NAME).apply { start() }
    private val mimeType = requireNotNull(codec.mimeType)
    private val mediaCodec = MediaCodec.createDecoderByType(mimeType)
    private val lock = Any()
    private val freeInputs = ArrayDeque<Int>()
    private val pending = ArrayDeque<MediaPacket>()
    private var outputScratch = ByteArray(INITIAL_SCRATCH_BYTES)

    @Volatile
    private var released = false

    init {
        val format = AudioCodecFormatBuilder.buildFormat(codec, configData).apply {
            setInteger(MediaFormat.KEY_PRIORITY, REALTIME_PRIORITY)
        }
        mediaCodec.setCallback(Callbacks(), Handler(thread.looper))
        mediaCodec.configure(format, null, null, 0)
        mediaCodec.start()
    }

    fun queue(packet: MediaPacket) = synchronized(lock) {
        if (released || packet.isConfig) return@synchronized
        if (pending.size >= MAX_PENDING_AUDIO_PACKETS) pending.removeFirst()
        pending.addLast(packet)
        drainLocked()
    }

    fun release() {
        synchronized(lock) {
            released = true
            pending.clear()
            freeInputs.clear()
        }
        runQuietly { mediaCodec.stop() }
        runQuietly { mediaCodec.release() }
        thread.quitSafely()
    }

    private fun drainLocked() {
        while (!released && freeInputs.isNotEmpty() && pending.isNotEmpty()) {
            queueInput(freeInputs.removeFirst(), pending.removeFirst())
        }
    }

    private fun queueInput(index: Int, packet: MediaPacket) {
        val buffer = mediaCodec.getInputBuffer(index) ?: return
        val fits = packet.data.size <= buffer.capacity()
        if (fits) {
            buffer.clear()
            buffer.put(packet.data)
        }
        val size = if (fits) packet.data.size else 0
        mediaCodec.queueInputBuffer(index, 0, size, packet.ptsMicros, 0)
    }

    private inner class Callbacks : MediaCodec.Callback() {

        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
            synchronized(lock) {
                if (released) return
                freeInputs.addLast(index)
                drainLocked()
            }
        }

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            if (released) return
            val length = info.size
            if (length > 0) {
                val outBuffer = codec.getOutputBuffer(index)
                if (outBuffer != null) {
                    if (outputScratch.size < length) outputScratch = ByteArray(length)
                    outBuffer.position(info.offset)
                    outBuffer.get(outputScratch, 0, length)
                    runQuietly { codec.releaseOutputBuffer(index, false) }
                    onDecodedPcm(outputScratch, length, info.presentationTimeUs)
                    return
                }
            }
            runQuietly { codec.releaseOutputBuffer(index, false) }
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            if (!released) onError(e)
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                return
            }
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }
            onOutputFormat(rate, channels)
        }
    }
}
