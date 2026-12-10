package `in`.hridayan.ashell.mirror.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.MirrorState
import `in`.hridayan.ashell.mirror.domain.model.VideoCodec
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import `in`.hridayan.ashell.mirror.domain.quality.EncoderFallback
import `in`.hridayan.ashell.mirror.domain.quality.QualityMode
import `in`.hridayan.ashell.mirror.domain.quality.QualityRequest
import `in`.hridayan.ashell.mirror.domain.quality.QualityResolver
import `in`.hridayan.ashell.mirror.domain.quality.QualitySelection
import `in`.hridayan.ashell.mirror.domain.quality.ResolvedQuality
import `in`.hridayan.ashell.mirror.domain.quality.StruggleDetector
import `in`.hridayan.ashell.mirror.domain.quality.TargetDevice
import `in`.hridayan.ashell.mirror.domain.quality.ViewerProfile
import `in`.hridayan.ashell.mirror.domain.repository.MirrorRepository
import `in`.hridayan.ashell.mirror.domain.repository.QualityRepository
import `in`.hridayan.ashell.mirror.presentation.model.QualityActions
import `in`.hridayan.ashell.mirror.presentation.model.QualityUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Chooses each session's video quality and reacts to how the stream does, for one mirror screen.
 *
 * Manual modes (`Saver`, `Balanced`, `Sharp`, `Custom`) are honored verbatim without silent
 * throttling; when sustained stalls occur on a wireless transport, quality switches transparently
 * to `QualityMode.AUTO` so the bottom sheet stays truthful.
 *
 * @param restartSession starts a new session, which asks [optionsForNextSession] again.
 */
class QualityController(
    private val transport: ExternalDeviceTransport,
    private val repository: MirrorRepository,
    private val qualityRepository: QualityRepository,
    private val resolver: QualityResolver,
    private val scope: CoroutineScope,
    private val restartSession: () -> Unit
) : QualityActions {

    private val _state = MutableStateFlow(QualityUiState(transport = transport))
    val state: StateFlow<QualityUiState> = _state.asStateFlow()

    private var target: TargetDevice? = null
    private var viewer: ViewerProfile? = null
    private var isCodecFallenBack = false
    private var suppressAutoSwitch = false
    private var lastManualBeforeAuto: QualitySelection? = null
    private var session = SessionWatch()

    init {
        scope.launch {
            qualityRepository.selection(transport).collect { s ->
                _state.update { it.copy(selection = s) }
            }
        }
        scope.launch {
            qualityRepository.isStatsOverlayOn.collect { on ->
                _state.update { it.copy(isStatsOverlayOn = on) }
            }
        }
        scope.launch {
            repository.stats.collect { stats ->
                _state.update { it.copy(stats = stats) }
                if (stats != null && session.struggle.onSample(stats)) {
                    handleStruggleTrigger()
                }
            }
        }
        scope.launch {
            repository.liveVideoProfile.collect { profile ->
                _state.update { it.copy(liveProfile = profile) }
            }
        }
        scope.launch {
            repository.linkStruggling.collect { struggling ->
                if (struggling) handleStruggleTrigger()
            }
        }
    }

    suspend fun optionsForNextSession(reported: TargetDevice): MirrorOptions {
        val viewerProfile = viewer ?: qualityRepository.viewerProfile().also { viewer = it }
        val device = reported.takeIf { it != TargetDevice.UNKNOWN }?.also { target = it }
            ?: target
            ?: TargetDevice.UNKNOWN
        val selection = qualityRepository.selection(transport).first()
        val resolved = resolve(selection, device, viewerProfile)

        session = SessionWatch()
        _state.update {
            it.copy(
                resolved = resolved,
                viewerRefreshRate = viewerProfile.refreshRate,
                supportedCodecs = viewerProfile.supportedCodecs
            )
        }
        return resolved.options
    }

    fun onSession(state: MirrorState) {
        when (state) {
            is MirrorState.Streaming -> state.videoSize?.let(::rememberEncoderFallback)
            is MirrorState.Failed -> if (state.error is MirrorError.EncoderFailed) fallBackToH264()
            else -> Unit
        }
    }

    override fun onApplyQuality(selection: QualitySelection) {
        if (selection == _state.value.selection) return
        lastManualBeforeAuto = null
        suppressAutoSwitch = false
        scope.launch {
            qualityRepository.saveSelection(transport, selection)
            isCodecFallenBack = false
            _state.update { it.copy(autoSwitchNotice = false, canUndoAutoSwitch = false) }
            restartSession()
        }
    }

    override fun onStatsOverlayChange(isOn: Boolean) {
        scope.launch { qualityRepository.setStatsOverlayOn(isOn) }
    }

    override fun onSwitchToAuto() {
        val current = _state.value.selection
        if (current.mode == QualityMode.AUTO) return
        val autoSelection = current.copy(mode = QualityMode.AUTO)
        scope.launch {
            qualityRepository.saveSelection(transport, autoSelection)
            isCodecFallenBack = false
            restartSession()
        }
    }

    override fun onKeepManual() {
        val previous = lastManualBeforeAuto ?: return
        lastManualBeforeAuto = null
        suppressAutoSwitch = true
        scope.launch {
            qualityRepository.saveSelection(transport, previous)
            isCodecFallenBack = false
            _state.update { it.copy(autoSwitchNotice = false, canUndoAutoSwitch = false) }
            restartSession()
        }
    }

    override fun onAutoSwitchNoticeShown() = _state.update { it.copy(autoSwitchNotice = false) }

    override fun onStruggleHintShown() = _state.update { it.copy(isStruggleHintPending = false) }

    override fun onCodecFallbackShown() = _state.update { it.copy(codecFallback = null) }

    override fun previewQuality(selection: QualitySelection): ResolvedQuality? {
        val viewerProfile = viewer ?: return null
        return resolve(selection, target ?: TargetDevice.UNKNOWN, viewerProfile)
    }

    private fun resolve(
        selection: QualitySelection,
        device: TargetDevice,
        viewerProfile: ViewerProfile
    ): ResolvedQuality {
        val isUsable = !isCodecFallenBack && selection.custom.codec in viewerProfile.supportedCodecs
        val custom = if (isUsable) selection.custom else selection.custom.copy(codec = VideoCodec.H264)
        val choice = selection.copy(custom = custom).choice
        val encoderLimit = device.serial?.let(qualityRepository::encoderLimit)
        val internetMode = (InternetAdbConnection.currentState as? InternetAdbState.Connected)
            ?.transportMode
            ?.takeIf { transport == ExternalDeviceTransport.INTERNET_ADB }
        return resolver.resolve(
            QualityRequest(
                choice = choice,
                transport = transport,
                target = device,
                viewer = viewerProfile,
                encoderLimit = encoderLimit,
                internetTransportMode = internetMode,
                fallbackToH264 = isCodecFallenBack
            )
        )
    }

    private fun rememberEncoderFallback(streamed: VideoSize) {
        if (session.hasCheckedEncoder) return
        session.hasCheckedEncoder = true
        val device = target ?: return
        val serial = device.serial ?: return
        val requested = _state.value.resolved?.options?.maxSize ?: return
        EncoderFallback.detect(
            requested,
            device.screen,
            streamed
        )?.let { qualityRepository.rememberEncoderLimit(serial, it) }
    }

    private fun fallBackToH264() {
        val failedCodec = _state.value.resolved?.options?.videoCodec ?: return
        if (failedCodec == VideoCodec.H264 || isCodecFallenBack) return
        isCodecFallenBack = true
        _state.update { it.copy(codecFallback = failedCodec) }
        restartSession()
    }

    private fun handleStruggleTrigger() {
        val current = _state.value.selection
        if (current.mode == QualityMode.AUTO) return
        if (transport != ExternalDeviceTransport.OTG && !suppressAutoSwitch) {
            lastManualBeforeAuto = current
            scope.launch {
                qualityRepository.saveSelection(transport, current.copy(mode = QualityMode.AUTO))
                isCodecFallenBack = false
                _state.update { it.copy(autoSwitchNotice = true, canUndoAutoSwitch = true) }
                restartSession()
            }
        } else {
            _state.update { it.copy(isStruggleHintPending = true) }
        }
    }

    private class SessionWatch {
        val struggle = StruggleDetector()
        var hasCheckedEncoder = false
    }
}
