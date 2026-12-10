package `in`.hridayan.ashell.mirror.presentation.model

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.mirror.domain.model.LiveVideoProfile
import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import `in`.hridayan.ashell.mirror.domain.model.VideoCodec
import `in`.hridayan.ashell.mirror.domain.quality.QualitySelection
import `in`.hridayan.ashell.mirror.domain.quality.ResolvedQuality

/**
 * The video quality as the sheet, the overlay and the hints show it.
 *
 * @property transport active mirroring transport, used to label Auto as recommended on wireless transports.
 * @property selection the choice saved for this transport.
 * @property resolved what the current session asked the server for, or null before it starts.
 * @property liveProfile live Auto tier currently active mid-session, or null when not adapting.
 * @property viewerRefreshRate this phone's highest refresh rate, once known.
 * @property supportedCodecs the codecs this phone can decode.
 * @property stats the last second of the stream, or null while nothing streams.
 * @property isStruggleHintPending the can't-keep-up hint should be shown with Switch to Auto action.
 * @property autoSwitchNotice manual mode automatically switched to Auto due to link struggle.
 * @property canUndoAutoSwitch true when a previous manual selection can be restored via Keep manual.
 * @property codecFallback the codec the device failed to encode, until its message has been shown.
 */
data class QualityUiState(
    val transport: ExternalDeviceTransport = ExternalDeviceTransport.OTG,
    val selection: QualitySelection = QualitySelection(),
    val resolved: ResolvedQuality? = null,
    val liveProfile: LiveVideoProfile? = null,
    val viewerRefreshRate: Int? = null,
    val supportedCodecs: Set<VideoCodec> = setOf(VideoCodec.H264),
    val isStatsOverlayOn: Boolean = false,
    val stats: StreamStats? = null,
    val isStruggleHintPending: Boolean = false,
    val autoSwitchNotice: Boolean = false,
    val canUndoAutoSwitch: Boolean = false,
    val codecFallback: VideoCodec? = null
)
