package `in`.hridayan.ashell.mirror.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.mirror.domain.audio.AudioCodecSelector
import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.domain.model.DEFAULT_AUDIO_BIT_RATE
import `in`.hridayan.ashell.mirror.domain.model.INTERNET_AUDIO_BIT_RATE
import `in`.hridayan.ashell.mirror.domain.model.MirrorError
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import `in`.hridayan.ashell.mirror.domain.model.MirrorState
import `in`.hridayan.ashell.mirror.domain.quality.TargetDevice
import `in`.hridayan.ashell.mirror.domain.quality.ViewerProfile
import `in`.hridayan.ashell.mirror.domain.repository.MirrorRepository
import `in`.hridayan.ashell.mirror.domain.repository.QualityRepository
import `in`.hridayan.ashell.mirror.presentation.model.AudioActions
import `in`.hridayan.ashell.mirror.presentation.model.AudioUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Manages audio routing preferences, codec compatibility/fallback, and unavailable notices for
 * one mirror screen.
 */
class AudioController(
    private val transport: ExternalDeviceTransport,
    private val repository: MirrorRepository,
    private val qualityRepository: QualityRepository,
    private val scope: CoroutineScope,
    private val restartSession: () -> Unit
) : AudioActions {

    private val _state = MutableStateFlow(AudioUiState())
    val state: StateFlow<AudioUiState> = _state.asStateFlow()

    private val failedCodecs = mutableSetOf<AudioCodec>()
    private var target: TargetDevice? = null
    private var viewer: ViewerProfile? = null
    private var currentCodec: AudioCodec? = null

    init {
        scope.launch {
            qualityRepository.isAudioEnabled(transport).collect { enabled ->
                _state.update { it.copy(isEnabled = enabled) }
            }
        }
        scope.launch { repository.audioStatus.collect(::onAudioStatus) }
    }

    suspend fun applyToOptions(
        videoOptions: MirrorOptions,
        reported: TargetDevice,
        viewerProfile: ViewerProfile
    ): MirrorOptions {
        viewer = viewerProfile
        val device = reported.takeIf { it != TargetDevice.UNKNOWN }?.also { target = it }
            ?: target
            ?: TargetDevice.UNKNOWN

        val codec = selectAudioCodec(device, viewerProfile)
        currentCodec = codec
        val audioBitRate = if (transport == ExternalDeviceTransport.INTERNET_ADB) {
            INTERNET_AUDIO_BIT_RATE
        } else {
            DEFAULT_AUDIO_BIT_RATE
        }
        return videoOptions.copy(
            audioEnabled = codec != null,
            audioCodec = codec ?: AudioCodec.OPUS,
            audioBitRate = audioBitRate
        )
    }

    private suspend fun selectAudioCodec(device: TargetDevice, viewerProfile: ViewerProfile): AudioCodec? {
        if (!qualityRepository.isAudioEnabled(transport).first()) return null
        if (!AudioCodecSelector.isTargetSupported(device.sdkVersion)) {
            notifyDisabled(AudioUnavailableReason.ANDROID_VERSION_UNSUPPORTED)
            return null
        }
        val selected = AudioCodecSelector.selectCodec(viewerProfile.supportedAudioCodecs, failedCodecs)
        if (selected == null) notifyDisabled(AudioUnavailableReason.DECODER_UNAVAILABLE)
        return selected
    }

    private suspend fun notifyDisabled(reason: AudioUnavailableReason) {
        qualityRepository.setAudioEnabled(transport, false)
        _state.update { it.copy(unavailableNotice = reason) }
    }

    fun onSession(session: MirrorState) {
        if (session !is MirrorState.Failed || session.error !is MirrorError.AudioEncoderFailed) return
        val active = currentCodec
        val viewerProfile = viewer
        val fallback = if (active != null && viewerProfile != null) {
            AudioCodecSelector.nextFallbackOnEncoderFailure(
                current = active,
                viewerSupported = viewerProfile.supportedAudioCodecs,
                failedCodecs = failedCodecs
            )
        } else {
            null
        }

        if (fallback != null && active != null) {
            failedCodecs += active
            restartSession()
            return
        }

        scope.launch {
            failedCodecs.clear()
            qualityRepository.setAudioEnabled(transport, false)
            _state.update { it.copy(unavailableNotice = AudioUnavailableReason.ENCODER_FAILED) }
            restartSession()
        }
    }

    override fun onToggleAudio() {
        val currentSession = repository.state.value
        if (currentSession is MirrorState.Starting || currentSession is MirrorState.Reconnecting) return

        val nextEnabled = !_state.value.isEnabled
        if (nextEnabled && !AudioCodecSelector.isTargetSupported(target?.sdkVersion)) {
            _state.update { it.copy(unavailableNotice = AudioUnavailableReason.ANDROID_VERSION_UNSUPPORTED) }
            return
        }

        failedCodecs.clear()
        scope.launch {
            qualityRepository.setAudioEnabled(transport, nextEnabled)
            restartSession()
        }
    }

    override fun onUnavailableNoticeShown() {
        _state.update { it.copy(unavailableNotice = null) }
    }

    private fun onAudioStatus(status: AudioStatus) {
        _state.update { it.copy(status = status) }
        if (status is AudioStatus.Unavailable) {
            _state.update { it.copy(unavailableNotice = status.reason) }
            scope.launch { qualityRepository.setAudioEnabled(transport, false) }
        }
    }
}
