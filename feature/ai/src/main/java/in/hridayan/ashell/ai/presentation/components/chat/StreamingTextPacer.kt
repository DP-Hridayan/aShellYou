package `in`.hridayan.ashell.ai.presentation.components.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

private const val INSTANT_DELTA_THRESHOLD = 12
private const val CATCHUP_FRAME_DIVISOR = 4
private const val MIN_CATCHUP_CHARS = 8

@Composable
fun rememberSmoothStreamingText(
    targetText: String,
    isStreaming: Boolean,
): String {
    var displayedLength by remember { mutableIntStateOf(targetText.length) }

    LaunchedEffect(targetText, isStreaming) {
        if (!isStreaming || targetText.length < displayedLength) {
            displayedLength = targetText.length
            return@LaunchedEffect
        }
        while (displayedLength < targetText.length) {
            val remaining = targetText.length - displayedLength
            if (remaining <= INSTANT_DELTA_THRESHOLD) {
                displayedLength = targetText.length
            } else {
                withFrameNanos {
                    val step = maxOf(MIN_CATCHUP_CHARS, remaining / CATCHUP_FRAME_DIVISOR)
                    displayedLength = minOf(targetText.length, displayedLength + step)
                }
            }
        }
    }

    return if (!isStreaming) {
        targetText
    } else {
        targetText.take(displayedLength.coerceAtMost(targetText.length))
    }
}
