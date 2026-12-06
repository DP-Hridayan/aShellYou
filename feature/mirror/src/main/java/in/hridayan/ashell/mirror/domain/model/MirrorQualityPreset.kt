package `in`.hridayan.ashell.mirror.domain.model

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport

private const val MEGABIT = 1_000_000
private const val KILOBIT = 1_000
private const val NATIVE_SIZE = 0
private const val INTERNET_MAX_FPS = 30
private const val INTERNET_SAVER_SIZE = 800
private const val INTERNET_BALANCED_SIZE = 1024
private const val INTERNET_SHARP_SIZE = 1280
private const val INTERNET_SAVER_KBPS = 800
private const val INTERNET_BALANCED_KBPS = 1_500
private const val INTERNET_SHARP_KBPS = 2_000
private const val INTERNET_VIDEO_CODEC_OPTIONS = "i-frame-interval=2"

/**
 * Named quality levels, each defined per transport because Wi-Fi has less headroom than a cable.
 * Sizes are long-edge limits, which is what the server's `max_size` means.
 */
enum class MirrorQualityPreset(
    val maxSize: Int,
    private val usbMegabits: Int,
    private val wifiMegabits: Int,
    val maxFps: Int
) {
    SAVER(maxSize = 1280, usbMegabits = 2, wifiMegabits = 2, maxFps = 30),
    BALANCED(maxSize = 1920, usbMegabits = 8, wifiMegabits = 4, maxFps = 60),
    SHARP(maxSize = NATIVE_SIZE, usbMegabits = 16, wifiMegabits = 8, maxFps = 60);

    fun toOptions(transport: ExternalDeviceTransport): MirrorOptions = when (transport) {
        ExternalDeviceTransport.OTG -> MirrorOptions(maxSize, usbMegabits * MEGABIT, maxFps)
        ExternalDeviceTransport.WIFI_ADB -> MirrorOptions(maxSize, wifiMegabits * MEGABIT, maxFps)
        ExternalDeviceTransport.INTERNET_ADB -> MirrorOptions(
            maxSize = internetMaxSize(),
            videoBitRate = internetKbps() * KILOBIT,
            maxFps = minOf(maxFps, INTERNET_MAX_FPS),
            videoCodecOptions = INTERNET_VIDEO_CODEC_OPTIONS
        )
    }

    private fun internetMaxSize(): Int = when (this) {
        SAVER -> INTERNET_SAVER_SIZE
        BALANCED -> INTERNET_BALANCED_SIZE
        SHARP -> INTERNET_SHARP_SIZE
    }

    private fun internetKbps(): Int = when (this) {
        SAVER -> INTERNET_SAVER_KBPS
        BALANCED -> INTERNET_BALANCED_KBPS
        SHARP -> INTERNET_SHARP_KBPS
    }
}
