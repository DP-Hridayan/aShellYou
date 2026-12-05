package `in`.hridayan.ashell.mirror.data.repository

import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.protocol.ServerLogSignal

private const val SERVER_ERROR_MARKER = "ERROR:"

/** Tracks server log signals across a single scrcpy session without bloating [MirrorRepositoryImpl]. */
internal class SessionSignalTracker(
    private val onInjectionDenied: () -> Unit,
    private val onAudioReasonRefined: (AudioUnavailableReason) -> Unit
) {

    @Volatile
    private var versionMismatch = false

    @Volatile
    private var encoderFailed = false

    @Volatile
    private var audioEncoderFailed = false

    @Volatile
    private var audioUnavailableReason: AudioUnavailableReason? = null

    fun onSignal(signal: ServerLogSignal) {
        when (signal) {
            ServerLogSignal.INJECTION_DENIED -> onInjectionDenied()
            ServerLogSignal.VERSION_MISMATCH -> versionMismatch = true
            ServerLogSignal.ENCODER_FAILED -> encoderFailed = true
            ServerLogSignal.AUDIO_ENCODER_FAILED -> audioEncoderFailed = true
            ServerLogSignal.AUDIO_DEVICE_LOCKED ->
                recordAudioReason(AudioUnavailableReason.DEVICE_LOCKED_ON_ANDROID_11)

            ServerLogSignal.AUDIO_UNSUPPORTED_ANDROID_VERSION ->
                recordAudioReason(AudioUnavailableReason.ANDROID_VERSION_UNSUPPORTED)

            ServerLogSignal.AUDIO_CAPTURE_FAILED ->
                if (audioUnavailableReason == null) {
                    recordAudioReason(AudioUnavailableReason.DISABLED_BY_DEVICE)
                }
        }
    }

    fun resolveAudioStatus(status: AudioStatus): AudioStatus = when (status) {
        is AudioStatus.Unavailable -> AudioStatus.Unavailable(audioUnavailableReason ?: status.reason)
        else -> status
    }

    fun resolveEndError(log: List<String>, connecting: Boolean): MirrorError? = when {
        versionMismatch -> MirrorError.ServerVersionMismatch
        encoderFailed -> MirrorError.EncoderFailed(log)
        audioEncoderFailed -> MirrorError.AudioEncoderFailed(log)
        connecting -> MirrorError.ConnectTimeout(log)
        log.any { SERVER_ERROR_MARKER in it } -> MirrorError.ServerExited(log)
        else -> null
    }

    private fun recordAudioReason(reason: AudioUnavailableReason) {
        audioUnavailableReason = reason
        onAudioReasonRefined(reason)
    }
}
