package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.MirrorQualityPreset
import `in`.hridayan.ashell.mirror.domain.model.VideoCodec
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import javax.inject.Inject
import kotlin.math.roundToInt

private val LONG_EDGE_STEPS = listOf(2560, 1920, 1600, 1280, 1024, 800)
private val FRAME_RATE_STEPS = listOf(90, 60, 30)
private const val SMOOTH_SIZE_FLOOR = 1280
private const val NATIVE_SIZE = 0
private const val DEFAULT_REFRESH_RATE = 60
private const val USB_FRAME_RATE_CAP = 120
private const val WIFI_FRAME_RATE_CAP = 60
private const val INTERNET_FRAME_RATE_CAP = 30
private const val INTERNET_UDP_FRAME_RATE_CAP = 60
private const val INTERNET_P2P_FRAME_RATE_CAP = 60
private const val INTERNET_MAX_LONG_EDGE = 1280
private const val INTERNET_UDP_MAX_LONG_EDGE = 1280
private const val INTERNET_P2P_MAX_LONG_EDGE = 1600
private const val USB_MEGABITS_CAP = 24
private const val WIFI_MEGABITS_CAP = 8
private const val INTERNET_RELAY_BPS_CAP = 1_500_000
private const val INTERNET_UDP_MEGABITS_CAP = 2
private const val INTERNET_P2P_MEGABITS_CAP = 4
private const val MIN_MEGABITS = 2
private const val INTERNET_MIN_MEGABITS = 1
private const val INTERNET_VIDEO_CODEC_OPTIONS = "i-frame-interval=20"
private const val MEGABIT = 1_000_000
private const val FULL_WEIGHT_FPS = 60
private const val EXTRA_FRAME_WEIGHT = 0.5
private const val H264_BITS_PER_PIXEL = 0.07
private const val H265_BITS_PER_PIXEL = 0.045
private const val AV1_BITS_PER_PIXEL = 0.04

/**
 * Turns a [QualityChoice] into the server options for one session.
 *
 * Auto streams at the lowest of the device's refresh rate, this phone's and the transport's cap,
 * at the largest size that fits on both screens. When this phone's decoder can't keep up, it keeps
 * the frame rate and gives up size, down to a 1280 px long edge, before it drops the frame rate.
 * Sizes step through the server's own fallback list, so a later server fallback lands on a size
 * this would also have chosen.
 */
class QualityResolver @Inject constructor() {

    fun resolve(request: QualityRequest): ResolvedQuality = when (val choice = request.choice) {
        QualityChoice.Auto -> resolveCustom(defaultAutoQuality(request), request, isAutoMode = true)
        is QualityChoice.Custom -> resolveCustom(choice.quality, request, isAutoMode = false)
        is QualityChoice.Preset -> resolvePreset(choice.preset, request)
    }

    private fun shouldPreferHevc(request: QualityRequest): Boolean =
        request.transport == ExternalDeviceTransport.INTERNET_ADB &&
            !request.fallbackToH264 &&
            VideoCodec.H265 in request.viewer.hardwareCodecs

    private fun defaultAutoQuality(request: QualityRequest): CustomQuality =
        CustomQuality(codec = if (shouldPreferHevc(request)) VideoCodec.H265 else VideoCodec.H264)

    private fun resolvePreset(preset: MirrorQualityPreset, request: QualityRequest): ResolvedQuality {
        val rawOptions = preset.toOptions(request.transport, request.internetTransportMode)
        val options = if (shouldPreferHevc(request)) rawOptions.copy(videoCodec = VideoCodec.H265) else rawOptions
        val maxSize = capToEncoder(options.maxSize, request.encoderLimit)
        return ResolvedQuality(
            options = options.copy(maxSize = maxSize),
            expectedSize = request.target.screen?.let { VideoScaling.scaled(it, maxSize) },
            limit = QualityLimit.CHOSEN
        )
    }

    private fun resolveCustom(
        quality: CustomQuality,
        request: QualityRequest,
        isAutoMode: Boolean
    ): ResolvedQuality {
        val bounds = Bounds.of(quality, request)
        val shape = request.target.screen ?: request.viewer.screen
        val pick = search(
            sizes = sizeCandidates(quality.resolution, bounds.fit),
            rates = frameRateCandidates(quality.frameRate, bounds.frameRateCeiling),
            fit = bounds.fit,
            fits = { edge, fps ->
                val size = VideoScaling.scaled(shape, edge)
                request.viewer.decoder.canDecode(quality.codec, size, fps)
            }
        )
        val scaledSize = VideoScaling.scaled(shape, pick.longEdge)
        val bitRate = bitRate(
            quality = quality,
            size = scaledSize,
            fps = pick.fps,
            transport = request.transport,
            internetMode = request.internetTransportMode
        )
        return ResolvedQuality(
            options = buildCustomOptions(quality, pick, bitRate.bits, request.transport, isAutoMode),
            expectedSize = request.target.screen?.let { VideoScaling.scaled(it, pick.longEdge) },
            limit = limitOf(quality, request, bounds, pick, bitRate)
        )
    }

    private fun buildCustomOptions(
        quality: CustomQuality,
        pick: Pick,
        bitRateBits: Int,
        transport: ExternalDeviceTransport,
        isAutoMode: Boolean
    ) = MirrorOptions(
        maxSize = pick.longEdge,
        videoBitRate = bitRateBits,
        maxFps = pick.fps,
        videoCodec = quality.codec,
        videoCodecOptions = INTERNET_VIDEO_CODEC_OPTIONS.takeIf {
            transport == ExternalDeviceTransport.INTERNET_ADB
        },
        isAdaptive = isAutoMode && transport != ExternalDeviceTransport.OTG,
        wirelessTuning = transport != ExternalDeviceTransport.OTG
    )

    private fun sizeCandidates(resolution: ResolutionChoice, fit: Int): List<Int> = when (resolution) {
        ResolutionChoice.Auto -> listOf(fit) + LONG_EDGE_STEPS.filter { it < fit }
        else -> listOf(fit)
    }

    private fun frameRateCandidates(frameRate: FrameRateChoice, ceiling: Int): List<Int> = when (frameRate) {
        FrameRateChoice.Auto -> listOf(ceiling) + FRAME_RATE_STEPS.filter { it < ceiling }
        else -> listOf(ceiling)
    }

    private fun search(sizes: List<Int>, rates: List<Int>, fit: Int, fits: (Int, Int) -> Boolean): Pick {
        val readable = sizes.filter { it >= minOf(SMOOTH_SIZE_FLOOR, fit) }
        val smooth = rates.firstNotNullOfOrNull { fps ->
            readable.firstOrNull { fits(it, fps) }?.let { Pick(it, fps) }
        }
        if (smooth != null) return smooth

        val slowest = rates.last()
        return Pick(sizes.firstOrNull { fits(it, slowest) } ?: sizes.last(), slowest)
    }

    private fun bitRate(
        quality: CustomQuality,
        size: VideoSize,
        fps: Int,
        transport: ExternalDeviceTransport,
        internetMode: InternetAdbTransportMode?
    ): BitRate = when (val bitrate = quality.bitrate) {
        is BitrateChoice.Fixed -> BitRate(bitrate.megabits * MEGABIT, isCapped = false)
        BitrateChoice.Auto -> autoBitRate(quality.codec, size, fps, transport, internetMode)
    }

    /** Screen content gains less from frames above 60 than camera video does, so they count for half. */
    private fun autoBitRate(
        codec: VideoCodec,
        size: VideoSize,
        fps: Int,
        transport: ExternalDeviceTransport,
        internetMode: InternetAdbTransportMode?
    ): BitRate {
        val weightedFps = if (fps <= FULL_WEIGHT_FPS) {
            fps.toDouble()
        } else {
            FULL_WEIGHT_FPS + (fps - FULL_WEIGHT_FPS) * EXTRA_FRAME_WEIGHT
        }
        val wanted = (size.width.toLong() * size.height * weightedFps * codec.bitsPerPixel()).roundToInt()
        val cap = transport.bitRateCapBps(internetMode)
        val floor = transport.minMegabits() * MEGABIT
        return BitRate(wanted.coerceIn(floor, cap), isCapped = wanted > cap)
    }

    private fun limitOf(
        quality: CustomQuality,
        request: QualityRequest,
        bounds: Bounds,
        pick: Pick,
        bitRate: BitRate
    ): QualityLimit = when {
        pick.longEdge < bounds.fit || pick.fps < bounds.frameRateCeiling -> QualityLimit.VIEWER_DECODER
        bounds.isEncoderBound(request) -> QualityLimit.TARGET_ENCODER
        bitRate.isCapped || bounds.isConnectionBound(quality, request) -> QualityLimit.CONNECTION
        quality.hasFixedValue() -> QualityLimit.CHOSEN
        bounds.isViewerBound(quality, request) -> QualityLimit.VIEWER_SCREEN
        else -> QualityLimit.TARGET_SCREEN
    }

    /** A long edge and frame rate the search settled on. */
    private data class Pick(val longEdge: Int, val fps: Int)

    /** @property isCapped true when Auto wanted more than the transport allows. */
    private data class BitRate(val bits: Int, val isCapped: Boolean)

    /**
     * The most a session could ask for before this phone's decoder has a say.
     *
     * @property fit the long edge both screens and any encoder limit allow, or 0 for native when the
     * device's screen is unknown.
     */
    private data class Bounds(
        val fit: Int,
        val frameRateCeiling: Int,
        val targetRefreshRate: Int,
        val transportFrameRateCap: Int
    ) {
        fun isEncoderBound(request: QualityRequest): Boolean {
            val limit = request.encoderLimit ?: return false
            val native = request.target.screen?.longEdge
            return fit == limit && (native == null || limit < native)
        }

        fun isConnectionBound(quality: CustomQuality, request: QualityRequest): Boolean {
            val fpsCapped = quality.frameRate == FrameRateChoice.Auto &&
                frameRateCeiling == transportFrameRateCap &&
                transportFrameRateCap < minOf(targetRefreshRate, request.viewer.refreshRate)
            val resCapped = request.transport == ExternalDeviceTransport.INTERNET_ADB &&
                quality.resolution == ResolutionChoice.Auto &&
                fit == request.transport.internetMaxLongEdge(request.internetTransportMode)
            return fpsCapped || resCapped
        }

        fun isViewerBound(quality: CustomQuality, request: QualityRequest): Boolean {
            val viewer = request.viewer
            val native = request.target.screen?.longEdge
            val sizeBound = quality.resolution == ResolutionChoice.Auto &&
                native != null && fit == viewer.screen.longEdge && viewer.screen.longEdge < native
            val rateBound = quality.frameRate == FrameRateChoice.Auto &&
                frameRateCeiling == viewer.refreshRate && viewer.refreshRate < targetRefreshRate
            return sizeBound || rateBound
        }

        companion object {
            fun of(quality: CustomQuality, request: QualityRequest): Bounds {
                val targetRefreshRate = request.target.refreshRate ?: DEFAULT_REFRESH_RATE
                val transportCap = request.transport.frameRateCap(request.internetTransportMode)
                val ceiling = when (val frameRate = quality.frameRate) {
                    is FrameRateChoice.Fixed -> frameRate.fps
                    FrameRateChoice.Auto -> minOf(targetRefreshRate, request.viewer.refreshRate, transportCap)
                }
                return Bounds(
                    fit = capToEncoder(fitLongEdge(quality.resolution, request), request.encoderLimit),
                    frameRateCeiling = ceiling,
                    targetRefreshRate = targetRefreshRate,
                    transportFrameRateCap = transportCap
                )
            }

            private fun fitLongEdge(resolution: ResolutionChoice, request: QualityRequest): Int {
                val native = request.target.screen?.longEdge
                val viewer = request.viewer.screen.longEdge
                return when (resolution) {
                    ResolutionChoice.Auto -> fitAutoLongEdge(
                        native = native,
                        viewer = viewer,
                        transport = request.transport,
                        internetMode = request.internetTransportMode
                    )
                    ResolutionChoice.Native -> native ?: NATIVE_SIZE
                    is ResolutionChoice.LongEdge -> native?.let { minOf(resolution.pixels, it) } ?: resolution.pixels
                }
            }

            private fun fitAutoLongEdge(
                native: Int?,
                viewer: Int,
                transport: ExternalDeviceTransport,
                internetMode: InternetAdbTransportMode?
            ): Int {
                val bounded = minOf(native ?: viewer, viewer)
                return if (transport == ExternalDeviceTransport.INTERNET_ADB) {
                    minOf(bounded, transport.internetMaxLongEdge(internetMode))
                } else {
                    bounded
                }
            }
        }
    }
}

private fun capToEncoder(maxSize: Int, encoderLimit: Int?): Int = when {
    encoderLimit == null -> maxSize
    maxSize <= NATIVE_SIZE -> encoderLimit
    else -> minOf(maxSize, encoderLimit)
}

private fun CustomQuality.hasFixedValue(): Boolean =
    resolution != ResolutionChoice.Auto || frameRate != FrameRateChoice.Auto || bitrate != BitrateChoice.Auto

private fun ExternalDeviceTransport.frameRateCap(internetMode: InternetAdbTransportMode? = null): Int =
    when (this) {
        ExternalDeviceTransport.OTG -> USB_FRAME_RATE_CAP
        ExternalDeviceTransport.WIFI_ADB -> WIFI_FRAME_RATE_CAP
        ExternalDeviceTransport.INTERNET_ADB -> when (internetMode) {
            InternetAdbTransportMode.DIRECT_P2P_KCP -> INTERNET_P2P_FRAME_RATE_CAP
            InternetAdbTransportMode.UDP_RELAY -> INTERNET_UDP_FRAME_RATE_CAP
            else -> INTERNET_FRAME_RATE_CAP
        }
    }

private fun ExternalDeviceTransport.internetMaxLongEdge(internetMode: InternetAdbTransportMode? = null): Int =
    when (internetMode) {
        InternetAdbTransportMode.DIRECT_P2P_KCP -> INTERNET_P2P_MAX_LONG_EDGE
        InternetAdbTransportMode.UDP_RELAY -> INTERNET_UDP_MAX_LONG_EDGE
        else -> INTERNET_MAX_LONG_EDGE
    }

private fun ExternalDeviceTransport.bitRateCapBps(internetMode: InternetAdbTransportMode? = null): Int =
    when (this) {
        ExternalDeviceTransport.OTG -> USB_MEGABITS_CAP * MEGABIT
        ExternalDeviceTransport.WIFI_ADB -> WIFI_MEGABITS_CAP * MEGABIT
        ExternalDeviceTransport.INTERNET_ADB -> when (internetMode) {
            InternetAdbTransportMode.DIRECT_P2P_KCP -> INTERNET_P2P_MEGABITS_CAP * MEGABIT
            InternetAdbTransportMode.UDP_RELAY -> INTERNET_UDP_MEGABITS_CAP * MEGABIT
            else -> INTERNET_RELAY_BPS_CAP
        }
    }

private fun ExternalDeviceTransport.minMegabits(): Int = when (this) {
    ExternalDeviceTransport.INTERNET_ADB -> INTERNET_MIN_MEGABITS
    ExternalDeviceTransport.OTG,
    ExternalDeviceTransport.WIFI_ADB -> MIN_MEGABITS
}

private fun VideoCodec.bitsPerPixel(): Double = when (this) {
    VideoCodec.H264 -> H264_BITS_PER_PIXEL
    VideoCodec.H265 -> H265_BITS_PER_PIXEL
    VideoCodec.AV1 -> AV1_BITS_PER_PIXEL
}
