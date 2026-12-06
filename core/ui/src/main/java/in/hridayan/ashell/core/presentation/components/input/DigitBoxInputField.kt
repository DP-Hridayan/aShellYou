package `in`.hridayan.ashell.core.presentation.components.input

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val MIN_DIGIT_BOX_SIZE = 28.dp
private val MAX_DIGIT_BOX_SIZE = 48.dp
private val COMPACT_DIGIT_BOX_THRESHOLD = 40.dp
private val STANDARD_DIGIT_GAP = 8.dp
private val COMPACT_DIGIT_GAP = 4.dp
private val COMPACT_WIDTH_THRESHOLD = 280.dp

/**
 * A multi-digit OTP-style input field for entering pairing codes.
 * Boxes scale evenly across the available width so all digits fit without clipping on narrow screens.
 */
@Composable
fun DigitBoxInputField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    digitCount: Int = 6
) {
    BasicTextField(
        state = state,
        inputTransformation = InputTransformation {
            val filtered = asCharSequence().filter { it.isDigit() }.take(digitCount)
            if (filtered.length != length || !asCharSequence().contentEquals(filtered)) {
                replace(0, length, filtered)
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        decorator = TextFieldDecorator {
            val currentText = state.text
            BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
                val gap = if (maxWidth < COMPACT_WIDTH_THRESHOLD) COMPACT_DIGIT_GAP else STANDARD_DIGIT_GAP
                val totalGap = gap * (digitCount - 1).coerceAtLeast(0)
                val boxSize = ((maxWidth - totalGap) / digitCount.coerceAtLeast(1))
                    .coerceIn(MIN_DIGIT_BOX_SIZE, MAX_DIGIT_BOX_SIZE)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(digitCount) { index ->
                        val char = currentText.getOrNull(index)?.toString() ?: ""
                        val isFocused = currentText.length == index

                        DigitBox(
                            digit = char,
                            isFocused = isFocused,
                            boxSize = boxSize
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun DigitBox(
    digit: String,
    isFocused: Boolean,
    boxSize: Dp
) {
    val borderColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        digit.isNotEmpty() -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val textStyle = if (boxSize < COMPACT_DIGIT_BOX_THRESHOLD) {
        MaterialTheme.typography.titleLarge
    } else {
        MaterialTheme.typography.headlineSmall
    }

    Box(
        modifier = Modifier
            .size(boxSize)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = borderColor,
                shape = MaterialTheme.shapes.small
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = digit,
            style = textStyle,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}
