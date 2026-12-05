package `in`.hridayan.ashell.mirror.presentation.model

import androidx.compose.runtime.Stable
import `in`.hridayan.ashell.mirror.domain.model.AudioStatus
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason

@Stable
interface AudioActions {
    fun onToggleAudio()
    fun onUnavailableNoticeShown()
}

data class AudioUiState(
    val isEnabled: Boolean = false,
    val status: AudioStatus = AudioStatus.Off,
    val unavailableNotice: AudioUnavailableReason? = null
)
