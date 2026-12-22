package `in`.hridayan.ashell.core.presentation.components.ai

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.domain.model.AiChatBubbleStyle
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble.aiBubbleAgent
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble.aiBubbleCookie
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble.aiBubbleLayered
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble.aiBubblePromptGlyph
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble.aiBubbleTerminal
import `in`.hridayan.ashell.core.resources.R

/**
 * Floating AI chat entry button supporting all configured [AiChatBubbleStyle] variants.
 */
@Composable
fun AiChatBubbleButton(
    style: AiChatBubbleStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bubbleSize: Dp = 62.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "aiBubblePressScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(R.string.adb_agent),
                onClick = withHaptic { onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AiChatBubbleVisual(
            style = style,
            bubbleSize = bubbleSize,
            contentDescription = stringResource(R.string.adb_agent),
            elevated = true,
        )
    }
}

/**
 * Non-interactive visual rendering of [style] for previews and style pickers.
 */
@Composable
fun AiChatBubbleVisual(
    style: AiChatBubbleStyle,
    modifier: Modifier = Modifier,
    bubbleSize: Dp = 56.dp,
    contentDescription: String? = null,
    elevated: Boolean = false,
) {
    if (style == AiChatBubbleStyle.EXTENDED_PILL) {
        ExtendedAiBubblePill(
            modifier = modifier,
            elevated = elevated,
        )
    } else {
        Image(
            modifier = modifier.size(bubbleSize),
            imageVector = style.toBubbleVector(),
            contentDescription = contentDescription,
        )
    }
}

@Composable
private fun ExtendedAiBubblePill(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val outerShape = RoundedCornerShape(
        topStart = 27.dp,
        topEnd = 27.dp,
        bottomEnd = 9.dp,
        bottomStart = 27.dp,
    )
    val keylineShape = RoundedCornerShape(
        topStart = 25.dp,
        topEnd = 25.dp,
        bottomEnd = 7.dp,
        bottomStart = 25.dp,
    )
    val innerShape = RoundedCornerShape(
        topStart = 24.dp,
        topEnd = 24.dp,
        bottomEnd = 6.dp,
        bottomStart = 24.dp,
    )

    Box(
        modifier = modifier
            .then(if (elevated) Modifier.shadow(elevation = 6.dp, shape = outerShape) else Modifier)
            .clip(outerShape)
            .background(scheme.onPrimaryContainer)
            .padding(2.dp)
            .clip(keylineShape)
            .background(scheme.onPrimary)
            .padding(1.dp)
            .clip(innerShape)
            .background(scheme.primary)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                modifier = Modifier.size(width = 28.dp, height = 21.dp),
                imageVector = DynamicColorImageVectors.aiBubblePromptGlyph(),
                contentDescription = null,
            )
            Text(
                text = stringResource(R.string.ai_chat_bubble_ask_agent),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AiChatBubbleStyle.toBubbleVector(): ImageVector = when (this) {
    AiChatBubbleStyle.TERMINAL_SPARK -> DynamicColorImageVectors.aiBubbleTerminal()
    AiChatBubbleStyle.SPARK_COOKIE -> DynamicColorImageVectors.aiBubbleCookie()
    AiChatBubbleStyle.AGENT_HEAD -> DynamicColorImageVectors.aiBubbleAgent()
    AiChatBubbleStyle.LAYERED_PULSE -> DynamicColorImageVectors.aiBubbleLayered()
    AiChatBubbleStyle.EXTENDED_PILL -> DynamicColorImageVectors.aiBubbleTerminal()
}
