package `in`.hridayan.ashell.mirror.domain.audio

import `in`.hridayan.ashell.mirror.domain.model.AudioCodec

const val MIN_AUDIO_SDK_VERSION = 30

/** Chooses the best supported audio codec for both the target device and this viewer. */
object AudioCodecSelector {

    private val preferredCodecs = listOf(AudioCodec.OPUS, AudioCodec.AAC, AudioCodec.RAW)

    fun isTargetSupported(sdkVersion: Int?): Boolean =
        sdkVersion == null || sdkVersion >= MIN_AUDIO_SDK_VERSION

    fun selectCodec(
        viewerSupported: Set<AudioCodec>,
        failedCodecs: Set<AudioCodec>
    ): AudioCodec? = preferredCodecs.firstOrNull { codec ->
        codec !in failedCodecs && (!codec.requiresDecoder || codec in viewerSupported)
    }

    /**
     * Only falls back across compressed codecs on target encoder failure (`Opus -> AAC`); if both
     * compressed encoders fail, the caller disables audio rather than flooding Wi-Fi with raw PCM.
     */
    fun nextFallbackOnEncoderFailure(
        current: AudioCodec,
        viewerSupported: Set<AudioCodec>,
        failedCodecs: Set<AudioCodec>
    ): AudioCodec? {
        val nextFailed = failedCodecs + current
        return listOf(AudioCodec.OPUS, AudioCodec.AAC).firstOrNull { codec ->
            codec !in nextFailed && codec in viewerSupported
        }
    }
}
