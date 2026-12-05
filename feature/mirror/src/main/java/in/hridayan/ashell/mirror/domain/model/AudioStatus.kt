package `in`.hridayan.ashell.mirror.domain.model

/** Current state of audio forwarding during a mirror session. */
sealed interface AudioStatus {

    data object Off : AudioStatus

    data object Starting : AudioStatus

    data class Active(val codec: AudioCodec) : AudioStatus

    data class Unavailable(val reason: AudioUnavailableReason) : AudioStatus
}

enum class AudioUnavailableReason {
    ANDROID_VERSION_UNSUPPORTED,
    DEVICE_LOCKED_ON_ANDROID_11,
    DECODER_UNAVAILABLE,
    ENCODER_FAILED,
    DISABLED_BY_DEVICE
}
