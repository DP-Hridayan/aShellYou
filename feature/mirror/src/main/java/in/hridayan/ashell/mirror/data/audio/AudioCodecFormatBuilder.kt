package `in`.hridayan.ashell.mirror.data.audio

import android.media.MediaFormat
import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val DEFAULT_SAMPLE_RATE = 48_000
private const val DEFAULT_CHANNELS = 2
private const val OPUS_PRE_SKIP_OFFSET = 10
private const val OPUS_HEAD_MIN_SIZE = 12
private const val OPUS_SEEK_PRE_ROLL_NS = 80_000_000L
private const val NANOS_PER_SECOND = 1_000_000_000L
private const val BYTE_MASK = 0xFF
private const val BITS_PER_BYTE = 8

internal object AudioCodecFormatBuilder {

    fun buildFormat(codec: AudioCodec, configData: ByteArray): MediaFormat {
        val mimeType = requireNotNull(codec.mimeType) { "Raw PCM codec does not use MediaCodec" }
        return MediaFormat.createAudioFormat(mimeType, DEFAULT_SAMPLE_RATE, DEFAULT_CHANNELS).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(configData))
            if (codec == AudioCodec.OPUS) {
                setByteBuffer("csd-1", nativeLongBuffer(opusCodecDelayNs(configData)))
                setByteBuffer("csd-2", nativeLongBuffer(OPUS_SEEK_PRE_ROLL_NS))
            }
        }
    }

    fun opusCodecDelayNs(opusHead: ByteArray): Long {
        if (opusHead.size < OPUS_HEAD_MIN_SIZE) return 0L
        val preSkipLow = opusHead[OPUS_PRE_SKIP_OFFSET].toInt() and BYTE_MASK
        val preSkipHigh = opusHead[OPUS_PRE_SKIP_OFFSET + 1].toInt() and BYTE_MASK
        val preSkipSamples = (preSkipHigh shl BITS_PER_BYTE) or preSkipLow
        return preSkipSamples.toLong() * NANOS_PER_SECOND / DEFAULT_SAMPLE_RATE
    }

    private fun nativeLongBuffer(value: Long): ByteBuffer =
        ByteBuffer.allocate(Long.SIZE_BYTES).order(ByteOrder.nativeOrder()).putLong(value).apply { flip() }
}
