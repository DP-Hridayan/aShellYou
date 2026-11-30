package `in`.hridayan.ashell.ai.presentation.components.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.ai.presentation.components.animatedcomposable.AnimatedStopIcon
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.card.CustomCardDefaults
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.resources.R

@Composable
fun PromptInputField(
    modifier: Modifier = Modifier,
    value: TextFieldValue = TextFieldValue(""),
    onValueChange: (TextFieldValue) -> Unit = {},
    isGenerating: Boolean,
    thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
    onThinkingLevelChange: (ThinkingLevel) -> Unit = {},
    onClickTrailingButton: () -> Unit,
) {
    CustomCard(
        modifier = modifier,
        shape = CustomCardDefaults.shape(24.dp),
        clickable = false,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
        ) {
            TextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                value = value,
                onValueChange = onValueChange,
                singleLine = false,
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                placeholder = {
                    Text(
                        text = stringResource(R.string.message_adb_agent),
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ThinkingLevelSelectorChip(
                    selected = thinkingLevel,
                    enabled = !isGenerating,
                    onSelect = onThinkingLevelChange,
                )
                ComposerActionButton(
                    isGenerating = isGenerating,
                    onClick = onClickTrailingButton,
                )
            }
        }
    }
}

@Composable
private fun ThinkingLevelSelectorChip(
    selected: ThinkingLevel,
    enabled: Boolean,
    onSelect: (ThinkingLevel) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val isElevated = selected == ThinkingLevel.MEDIUM || selected == ThinkingLevel.HIGH
    val containerColor = if (isElevated) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    }
    val contentColor = if (isElevated) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    val borderColor = if (isElevated) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }

    Box {
        Surface(
            onClick = withHaptic { expanded = true },
            enabled = enabled,
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = selected.icon(),
                    contentDescription = stringResource(R.string.thinking_level),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(selected.labelRes()),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ThinkingLevel.entries.forEach { level ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = stringResource(level.labelRes()),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(level.descriptionRes()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = level.icon(),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (level == selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    onClick = withHaptic {
                        expanded = false
                        onSelect(level)
                    },
                )
            }
        }
    }
}

@Composable
private fun ComposerActionButton(
    isGenerating: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        if (isGenerating) {
            AnimatedStopIcon(tint = MaterialTheme.colorScheme.error)
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Send",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

internal fun ThinkingLevel.labelRes(): Int = when (this) {
    ThinkingLevel.AUTO -> R.string.thinking_level_auto
    ThinkingLevel.OFF -> R.string.thinking_level_off
    ThinkingLevel.LOW -> R.string.thinking_level_low
    ThinkingLevel.MEDIUM -> R.string.thinking_level_medium
    ThinkingLevel.HIGH -> R.string.thinking_level_high
}

private fun ThinkingLevel.descriptionRes(): Int = when (this) {
    ThinkingLevel.AUTO -> R.string.des_thinking_level_auto
    ThinkingLevel.OFF -> R.string.des_thinking_level_off
    ThinkingLevel.LOW -> R.string.des_thinking_level_low
    ThinkingLevel.MEDIUM -> R.string.des_thinking_level_medium
    ThinkingLevel.HIGH -> R.string.des_thinking_level_high
}

private fun ThinkingLevel.icon(): ImageVector = when (this) {
    ThinkingLevel.AUTO -> Icons.Rounded.AutoAwesome
    ThinkingLevel.OFF -> Icons.Rounded.FlashOff
    ThinkingLevel.LOW -> Icons.Rounded.Bolt
    ThinkingLevel.MEDIUM -> Icons.Rounded.Lightbulb
    ThinkingLevel.HIGH -> Icons.Rounded.Psychology
}
