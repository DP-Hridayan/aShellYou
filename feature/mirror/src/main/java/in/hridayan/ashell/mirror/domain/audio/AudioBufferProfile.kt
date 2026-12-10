package `in`.hridayan.ashell.mirror.domain.audio

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport

private const val USB_TARGET_BUFFER_MS = 50
private const val USB_MAX_BUFFER_MS = 120
private const val USB_INITIAL_EXTRA_BUFFER_MS = 10
private const val USB_SILENCE_PAUSE_MS = 250
private const val USB_PREROLL_TIMEOUT_MS = 60L
private const val USB_OUTPUT_BUFFER_MS = 80
private const val USB_EMA_WINDOW = 64.0
private const val USB_ENGAGE_THRESHOLD_MS = 4.0
private const val USB_DISENGAGE_THRESHOLD_MS = 1.5
private const val USB_COMPENSATION_HORIZON_SECONDS = 4.0
private const val USB_MAX_RATE_OFFSET = 0.015

private const val WIFI_TARGET_BUFFER_MS = 140
private const val WIFI_MAX_BUFFER_MS = 320
private const val WIFI_INITIAL_EXTRA_BUFFER_MS = 40
private const val WIFI_SILENCE_PAUSE_MS = 400
private const val WIFI_PREROLL_TIMEOUT_MS = 150L
private const val WIFI_OUTPUT_BUFFER_MS = 220
private const val WIFI_EMA_WINDOW = 256.0
private const val WIFI_ENGAGE_THRESHOLD_MS = 18.0
private const val WIFI_DISENGAGE_THRESHOLD_MS = 6.0
private const val WIFI_COMPENSATION_HORIZON_SECONDS = 8.0
private const val WIFI_MAX_RATE_OFFSET = 0.010

/**
 * Buffering and AudioTrack timing profile matched to the active ADB transport's jitter
 * characteristics: OTG stays at low latency (~50 ms), whereas Wi-Fi widens buffering and disables
 * FastMixer low-latency mode to absorb TCP/TLS bursts cleanly.
 */
data class AudioBufferProfile(
    val targetBufferMs: Int = USB_TARGET_BUFFER_MS,
    val maxBufferMs: Int = USB_MAX_BUFFER_MS,
    val initialExtraBufferMs: Int = USB_INITIAL_EXTRA_BUFFER_MS,
    val silencePauseMs: Int = USB_SILENCE_PAUSE_MS,
    val prerollTimeoutMs: Long = USB_PREROLL_TIMEOUT_MS,
    val outputBufferMs: Int = USB_OUTPUT_BUFFER_MS,
    val lowLatencyMode: Boolean = true,
    val emaWindow: Double = USB_EMA_WINDOW,
    val engageThresholdMs: Double = USB_ENGAGE_THRESHOLD_MS,
    val disengageThresholdMs: Double = USB_DISENGAGE_THRESHOLD_MS,
    val compensationHorizonSeconds: Double = USB_COMPENSATION_HORIZON_SECONDS,
    val maxRateOffset: Double = USB_MAX_RATE_OFFSET
) {
    companion object {
        private const val INTERNET_TARGET_BUFFER_MS = 180
        private const val INTERNET_MAX_BUFFER_MS = 420
        private const val INTERNET_PREROLL_TIMEOUT_MS = 180L
        private const val INTERNET_OUTPUT_BUFFER_MS = 260

        fun forTransport(transport: ExternalDeviceTransport): AudioBufferProfile = when (transport) {
            ExternalDeviceTransport.OTG -> AudioBufferProfile()
            ExternalDeviceTransport.WIFI_ADB -> networkedProfile(
                targetBufferMs = WIFI_TARGET_BUFFER_MS,
                maxBufferMs = WIFI_MAX_BUFFER_MS,
                prerollTimeoutMs = WIFI_PREROLL_TIMEOUT_MS,
                outputBufferMs = WIFI_OUTPUT_BUFFER_MS
            )

            ExternalDeviceTransport.INTERNET_ADB -> networkedProfile(
                targetBufferMs = INTERNET_TARGET_BUFFER_MS,
                maxBufferMs = INTERNET_MAX_BUFFER_MS,
                prerollTimeoutMs = INTERNET_PREROLL_TIMEOUT_MS,
                outputBufferMs = INTERNET_OUTPUT_BUFFER_MS
            )
        }

        private fun networkedProfile(
            targetBufferMs: Int,
            maxBufferMs: Int,
            prerollTimeoutMs: Long,
            outputBufferMs: Int
        ): AudioBufferProfile = AudioBufferProfile(
            targetBufferMs = targetBufferMs,
            maxBufferMs = maxBufferMs,
            initialExtraBufferMs = WIFI_INITIAL_EXTRA_BUFFER_MS,
            silencePauseMs = WIFI_SILENCE_PAUSE_MS,
            prerollTimeoutMs = prerollTimeoutMs,
            outputBufferMs = outputBufferMs,
            lowLatencyMode = false,
            emaWindow = WIFI_EMA_WINDOW,
            engageThresholdMs = WIFI_ENGAGE_THRESHOLD_MS,
            disengageThresholdMs = WIFI_DISENGAGE_THRESHOLD_MS,
            compensationHorizonSeconds = WIFI_COMPENSATION_HORIZON_SECONDS,
            maxRateOffset = WIFI_MAX_RATE_OFFSET
        )
    }
}
