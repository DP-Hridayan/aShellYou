package `in`.hridayan.ashell.mirror.presentation.screens

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.mirror.domain.model.AudioUnavailableReason
import `in`.hridayan.ashell.mirror.presentation.model.AudioActions
import `in`.hridayan.ashell.mirror.presentation.model.AudioUiState

/**
 * Shows non-fatal snackbar explanations whenever the connected device disables or rejects audio
 * forwarding while video continues normally.
 */
@Composable
internal fun AudioHints(state: AudioUiState, hostState: SnackbarHostState, actions: AudioActions) {
    val reason = state.unavailableNotice
    val message = reason?.let { stringResource(it.messageRes()) }
    LaunchedEffect(reason, message) {
        if (message == null) return@LaunchedEffect
        hostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        actions.onUnavailableNoticeShown()
    }
}

private fun AudioUnavailableReason.messageRes(): Int = when (this) {
    AudioUnavailableReason.ANDROID_VERSION_UNSUPPORTED -> R.string.mirror_audio_requires_android_11
    AudioUnavailableReason.DEVICE_LOCKED_ON_ANDROID_11 -> R.string.mirror_audio_unlock_device
    AudioUnavailableReason.DECODER_UNAVAILABLE -> R.string.mirror_audio_decoder_unavailable
    AudioUnavailableReason.ENCODER_FAILED -> R.string.mirror_audio_encoder_failed
    AudioUnavailableReason.DISABLED_BY_DEVICE -> R.string.mirror_audio_unavailable
}
