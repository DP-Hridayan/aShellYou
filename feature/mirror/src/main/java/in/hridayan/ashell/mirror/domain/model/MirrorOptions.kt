package `in`.hridayan.ashell.mirror.domain.model

const val DEFAULT_AUDIO_BIT_RATE = 128_000
const val INTERNET_AUDIO_BIT_RATE = 64_000

/**
 * The capture settings a session starts the server with. The server fixes them for its lifetime, so
 * changing any of them means starting a new session.
 *
 * @property maxSize the longest edge of the video in pixels, or 0 for the device's native size.
 * @property videoBitRate the encoder's target bitrate in bits per second.
 * @property maxFps an upper bound on frames per second. The stream is variable rate, so a still
 * screen sends far fewer.
 * @property videoEncoder a specific device encoder to use, or null for the device's default.
 * @property audioEnabled whether the server opens an audio stream (`REMOTE_SUBMIX` output capture).
 * @property audioCodec the audio codec requested when [audioEnabled] is true.
 * @property audioBitRate target compressed audio bitrate in bits per second.
 * @property videoCodecOptions optional comma-separated scrcpy `video_codec_options` entries.
 * @property isAdaptive true only in Auto mode on wireless transports, allowing live bitrate/FPS/resolution adaptation.
 * @property wirelessTuning true on any Wi-Fi or Internet ADB session (including presets/custom), enabling CBR, low-latency stall protection, and idle repeat throttling while keeping OTG untouched.
 */
data class MirrorOptions(
    val maxSize: Int,
    val videoBitRate: Int,
    val maxFps: Int,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val videoEncoder: String? = null,
    val audioEnabled: Boolean = false,
    val audioCodec: AudioCodec = AudioCodec.OPUS,
    val audioBitRate: Int = DEFAULT_AUDIO_BIT_RATE,
    val videoCodecOptions: String? = null,
    val isAdaptive: Boolean = false,
    val wirelessTuning: Boolean = false
)

/** Active live capture tier reported while Auto mode adapts mid-session. */
data class LiveVideoProfile(
    val maxSize: Int,
    val maxFps: Int,
    val bitRate: Int
)
