package `in`.hridayan.ashell.mirror.presentation.screens

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.mirror.presentation.model.QualityActions
import `in`.hridayan.ashell.mirror.presentation.model.QualityUiState

/**
 * The quality messages: a notice when a struggling manual mode switches to Auto (with an undo to
 * Keep manual), a prompt to switch to Auto when keeping manual struggles, and a codec fallback
 * notice. Each flag clears only after its snackbar closes so recomposition doesn't dismiss it.
 */
@Composable
internal fun QualityHints(state: QualityUiState, hostState: SnackbarHostState, actions: QualityActions) {
    val switched = stringResource(R.string.quality_switched_to_auto)
    val keepManual = stringResource(R.string.keep_manual)
    LaunchedEffect(state.autoSwitchNotice) {
        if (!state.autoSwitchNotice) return@LaunchedEffect
        val actionLabel = keepManual.takeIf { state.canUndoAutoSwitch }
        val result = hostState.showSnackbar(switched, actionLabel = actionLabel, duration = SnackbarDuration.Long)
        actions.onAutoSwitchNoticeShown()
        if (result == SnackbarResult.ActionPerformed) actions.onKeepManual()
    }

    val struggling = stringResource(R.string.video_struggling)
    val switchToAuto = stringResource(R.string.switch_to_auto)
    LaunchedEffect(state.isStruggleHintPending) {
        if (!state.isStruggleHintPending) return@LaunchedEffect
        val result = hostState.showSnackbar(struggling, actionLabel = switchToAuto, duration = SnackbarDuration.Long)
        actions.onStruggleHintShown()
        if (result == SnackbarResult.ActionPerformed) actions.onSwitchToAuto()
    }

    val fallback = state.codecFallback?.let { stringResource(R.string.codec_fallback, it.displayName) }
    LaunchedEffect(fallback) {
        if (fallback == null) return@LaunchedEffect
        hostState.showSnackbar(fallback)
        actions.onCodecFallbackShown()
    }
}
