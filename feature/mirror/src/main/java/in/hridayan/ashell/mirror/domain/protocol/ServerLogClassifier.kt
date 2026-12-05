package `in`.hridayan.ashell.mirror.domain.protocol

/** A server log line that changes what the session should do. */
enum class ServerLogSignal {
    /** The device refused input injection; video keeps working, so the session goes view only. */
    INJECTION_DENIED,
    VERSION_MISMATCH,
    ENCODER_FAILED,
    AUDIO_ENCODER_FAILED,
    AUDIO_DEVICE_LOCKED,
    AUDIO_UNSUPPORTED_ANDROID_VERSION,
    AUDIO_CAPTURE_FAILED
}

/** Recognises the v5.0.1 server's log messages that the session reacts to. */
object ServerLogClassifier {

    private const val INJECTION_MARKER = "INJECT_EVENTS"
    private const val VERSION_MARKER = "does not match the client"
    private const val AUDIO_LOCKED_MARKER = "On Android 11, audio capture must be started in the foreground"
    private const val AUDIO_OLD_ANDROID_MARKER = "Audio disabled: it is not supported before Android 11"
    private const val AUDIO_CAPTURE_MARKER = "Failed to start audio capture"

    /**
     * Only failures to create the encoder. Errors logged while streaming, such as "Video encoding
     * error", are also what the server prints when its video socket is reset, so they say nothing
     * about the encoder.
     */
    private val encoderMarkers = listOf(
        "Could not create default video encoder",
        "Could not create video encoder",
        "Video encoder '"
    )

    private val audioEncoderMarkers = listOf(
        "Could not create default audio encoder",
        "Could not create audio encoder",
        "Audio encoder '"
    )

    fun classify(line: String): ServerLogSignal? = when {
        INJECTION_MARKER in line -> ServerLogSignal.INJECTION_DENIED
        VERSION_MARKER in line -> ServerLogSignal.VERSION_MISMATCH
        encoderMarkers.any { it in line } -> ServerLogSignal.ENCODER_FAILED
        audioEncoderMarkers.any { it in line } -> ServerLogSignal.AUDIO_ENCODER_FAILED
        AUDIO_LOCKED_MARKER in line -> ServerLogSignal.AUDIO_DEVICE_LOCKED
        AUDIO_OLD_ANDROID_MARKER in line -> ServerLogSignal.AUDIO_UNSUPPORTED_ANDROID_VERSION
        AUDIO_CAPTURE_MARKER in line -> ServerLogSignal.AUDIO_CAPTURE_FAILED
        else -> null
    }
}
