package `in`.hridayan.ashell.ai.presentation.components.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.ai.domain.model.LiveAgentStep
import `in`.hridayan.ashell.ai.presentation.model.AgentStepUiModel
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.ClipboardUtils

private const val MILLIS_PER_SECOND = 1000L

@Composable
fun AgentThinkingBlock(
    turn: ChatUiItem.AgentTurn,
    isExpandedOverride: Boolean?,
    onToggleExpand: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var inspectedOutput by remember { mutableStateOf<AgentStepUiModel?>(null) }

    val isLiveBeforeAnswer = turn.isRunning && !turn.isAnswering
    val showFullTimeline = isExpandedOverride == true
    val showLivePreview = isExpandedOverride == null && isLiveBeforeAnswer
    val isBodyVisible = showFullTimeline || showLivePreview

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AgentThinkingHeader(
            turn = turn,
            isExpanded = isBodyVisible,
            onClick = withHaptic { onToggleExpand(!isBodyVisible) },
        )

        AnimatedVisibility(
            visible = showLivePreview,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
        ) {
            AgentLivePreview(
                steps = turn.steps,
                onClickExpand = withHaptic { onToggleExpand(true) },
            )
        }

        AnimatedVisibility(
            visible = showFullTimeline && turn.steps.isNotEmpty(),
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
        ) {
            AgentTimelineBody(
                steps = turn.steps,
                onInspectOutput = { inspectedOutput = it },
            )
        }
    }

    inspectedOutput?.let { step ->
        FullToolOutputDialog(
            step = step,
            onDismiss = { inspectedOutput = null },
        )
    }
}

@Composable
private fun AgentThinkingHeader(
    turn: ChatUiItem.AgentTurn,
    isExpanded: Boolean,
    onClick: () -> Unit,
) {
    val summaryText = buildAgentSummaryLabel(turn)
    val canToggle = turn.steps.isNotEmpty() || turn.isRunning
    val isActivePreAnswer = turn.isRunning && !turn.isAnswering

    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(enabled = canToggle, onClick = onClick),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActivePreAnswer) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isActivePreAnswer) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Text(
                text = summaryText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )

            if (turn.steps.isNotEmpty()) {
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AgentLivePreview(
    steps: List<AgentStepUiModel>,
    onClickExpand: () -> Unit,
) {
    val latestThought = steps.lastOrNull { it.kind == LiveAgentStep.Kind.THINKING }
    val latestTool = steps.lastOrNull { it.kind == LiveAgentStep.Kind.TOOL }
    if (latestThought == null && latestTool == null) return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClickExpand),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (latestTool != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (latestTool.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.6.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = buildToolHeadline(latestTool),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (latestThought != null) {
                val smoothed = rememberSmoothStreamingText(
                    targetText = latestThought.detail,
                    isStreaming = latestThought.isRunning,
                )
                val scrollState = rememberScrollState()
                LaunchedEffect(smoothed.length) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 108.dp)
                        .verticalScroll(scrollState),
                ) {
                    Text(
                        text = smoothed,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentTimelineBody(
    steps: List<AgentStepUiModel>,
    onInspectOutput: (AgentStepUiModel) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            steps.forEachIndexed { index, step ->
                AgentTimelineStepRow(
                    step = step,
                    isLast = index == steps.lastIndex,
                    onInspectOutput = { onInspectOutput(step) },
                )
            }
        }
    }
}

@Composable
private fun AgentTimelineStepRow(
    step: AgentStepUiModel,
    isLast: Boolean,
    onInspectOutput: () -> Unit,
) {
    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(end = 10.dp, top = 2.dp),
        ) {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    step.isRunning -> CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.8.dp,
                    )

                    step.kind == LiveAgentStep.Kind.TOOL -> Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )

                    else -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 2.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = step.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                fontFamily = if (step.kind == LiveAgentStep.Kind.TOOL) {
                    FontFamily.Monospace
                } else {
                    FontFamily.Default
                },
                color = MaterialTheme.colorScheme.primary,
            )

            if (step.kind == LiveAgentStep.Kind.THINKING) {
                ThoughtStepContent(text = step.detail, isStreaming = step.isRunning)
            } else {
                ToolStepContent(step = step, onInspectOutput = onInspectOutput)
            }
        }
    }
}

@Composable
private fun ThoughtStepContent(text: String, isStreaming: Boolean) {
    val smoothed = rememberSmoothStreamingText(targetText = text, isStreaming = isStreaming)
    val scrollState = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .verticalScroll(scrollState),
    ) {
        if (isStreaming) {
            Text(
                text = smoothed,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SelectionContainer {
                Text(
                    text = smoothed,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ToolStepContent(
    step: AgentStepUiModel,
    onInspectOutput: () -> Unit,
) {
    val context = LocalContext.current

    if (step.detail.isNotBlank()) {
        Text(
            text = step.detail,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (step.output != null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = step.output,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (step.fullOutput != null) {
                        TextButton(onClick = withHaptic { onInspectOutput() }) {
                            Text(
                                text = stringResource(R.string.agent_view_full_output),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    TextButton(
                        onClick = withHaptic {
                            ClipboardUtils.copyToClipboard(
                                text = step.fullOutput ?: step.output,
                                context = context,
                            )
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.copy),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullToolOutputDialog(
    step: AgentStepUiModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val fullText = step.fullOutput ?: step.output.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${stringResource(R.string.agent_full_output_title)} · ${step.title}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            val scrollState = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .verticalScroll(scrollState),
            ) {
                SelectionContainer {
                    Text(
                        text = fullText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
        dismissButton = {
            TextButton(
                onClick = withHaptic {
                    ClipboardUtils.copyToClipboard(text = fullText, context = context)
                },
            ) {
                Text(stringResource(R.string.copy))
            }
        },
    )
}

@Composable
private fun buildAgentSummaryLabel(turn: ChatUiItem.AgentTurn): String {
    val parts = buildList {
        if (turn.isRunning && !turn.isAnswering) {
            add(
                turn.activeToolName?.let { stringResource(R.string.agent_running_tool, it) }
                    ?: stringResource(R.string.agent_thinking_in_progress)
            )
        } else {
            val durationLabel = when {
                turn.elapsedMillis == null -> stringResource(R.string.agent_thought_process)
                turn.elapsedMillis < MILLIS_PER_SECOND ->
                    stringResource(R.string.agent_thought_duration_less_than_second)

                else -> stringResource(
                    R.string.agent_thought_duration_seconds,
                    (turn.elapsedMillis / MILLIS_PER_SECOND).toInt(),
                )
            }
            add(durationLabel)
            if (turn.steps.isNotEmpty()) {
                add(pluralStringResource(R.plurals.agent_step_count, turn.steps.size, turn.steps.size))
            }
        }
        turn.modelId?.takeIf { it.isNotBlank() }?.let(::add)
        turn.thinkingLevel?.let { add(stringResource(it.labelRes())) }
    }
    return parts.joinToString(" · ")
}

private fun buildToolHeadline(step: AgentStepUiModel): String {
    val singleLineDetail = step.detail.lineSequence().firstOrNull().orEmpty().trim()
    return if (singleLineDetail.isBlank()) {
        step.title
    } else {
        "${step.title}  $singleLineDetail"
    }
}
