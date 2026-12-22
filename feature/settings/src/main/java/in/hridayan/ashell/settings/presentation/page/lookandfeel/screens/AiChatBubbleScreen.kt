package `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.domain.model.AiChatBubbleStyle
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.navigateBack
import `in`.hridayan.ashell.core.presentation.components.ai.AiChatBubbleVisual
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.scaffold.AppScaffold
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.settingsgraph.ui.SettingsColumn

@Composable
fun AiChatBubbleScreen(modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    val settings = LocalSettings.current
    val hapticsEnabled = settings[SettingsKeys.HapticsAndVibration]
    val bubbleEnabled = settings[SettingsKeys.AiChatBubbleEnabled]
    val selectedStyle = AiChatBubbleStyle.fromId(settings[SettingsKeys.AiChatBubbleStyleKey])
    val listState = rememberLazyListState()
    val topAppBarState = rememberTopAppBarState()

    AppScaffold(
        onNavigateBack = { navController.navigateBack() },
        modifier = modifier,
        listState = listState,
        topAppBarState = topAppBarState,
        topBarTitle = stringResource(R.string.ai_chat_bubble),
        content = { innerPadding, topBarScrollBehavior ->
            SettingsColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(topBarScrollBehavior.nestedScrollConnection),
                listState = listState,
                contentPadding = innerPadding,
                topAppBarScrollBehavior = topBarScrollBehavior,
                hapticsEnabled = hapticsEnabled,
            ) {
                item(key = "ai_chat_bubble_preview") {
                    AiChatBubblePreviewHeader(
                        selectedStyle = selectedStyle,
                    )
                }

                group {
                    switchItem(SettingsKeys.AiChatBubbleEnabled) {
                        title(R.string.ai_chat_bubble_show)
                        description(R.string.des_ai_chat_bubble_show)
                        icon(R.drawable.ic_chat_bubble)
                    }
                }

                item(key = "ai_chat_bubble_style_picker") {
                    AiChatBubbleStylePicker(
                        selectedStyle = selectedStyle,
                        enabled = bubbleEnabled,
                        onSelectStyle = { style ->
                            settings.set(SettingsKeys.AiChatBubbleStyleKey, style.id)
                        },
                    )
                }

                item(key = "spacer_bottom") {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(25.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun AiChatBubblePreviewHeader(
    selectedStyle: AiChatBubbleStyle,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.9f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "aiBubblePreviewScale",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = withHaptic { },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AiChatBubbleVisual(
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            style = selectedStyle,
            bubbleSize = 84.dp,
            elevated = selectedStyle == AiChatBubbleStyle.EXTENDED_PILL,
        )
    }
}

@Composable
private fun AiChatBubbleStylePicker(
    selectedStyle: AiChatBubbleStyle,
    enabled: Boolean,
    onSelectStyle: (AiChatBubbleStyle) -> Unit,
) {
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.4f,
        label = "aiBubblePickerAlpha",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            modifier = Modifier.padding(
                start = 20.dp,
                end = 20.dp,
                top = 30.dp,
                bottom = 10.dp,
            ),
            text = stringResource(R.string.ai_chat_bubble_style),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        FlexBox(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(14.dp)
                .alpha(contentAlpha),
            config = {
                direction(FlexDirection.Row)
                wrap(FlexWrap.Wrap)
                gap(10.dp)
                alignItems(FlexAlignItems.Stretch)
            },
        ) {
            AiChatBubbleStyle.entries.forEach { style ->
                val isExtended = style == AiChatBubbleStyle.EXTENDED_PILL
                AiChatBubbleStyleSwatch(
                    modifier = Modifier
                        .flex { grow(if (isExtended) 2f else 1f) }
                        .height(72.dp)
                        .widthIn(min = if (isExtended) 160.dp else 64.dp),
                    style = style,
                    isSelected = style == selectedStyle,
                    enabled = enabled,
                    onClick = { onSelectStyle(style) },
                )
            }
        }
    }
}

@Composable
private fun AiChatBubbleStyleSwatch(
    style: AiChatBubbleStyle,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        label = "aiBubbleSwatchContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) scheme.primary else scheme.outlineVariant,
        label = "aiBubbleSwatchBorder",
    )
    val accessibilityLabel = stringResource(style.contentDescriptionResId())
    val tileShape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .clip(tileShape)
            .background(containerColor)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = borderColor,
                shape = tileShape,
            )
            .semantics {
                contentDescription = accessibilityLabel
                selected = isSelected
            }
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                onClick = withHaptic { onClick() },
            )
            .padding(horizontal = if (style == AiChatBubbleStyle.EXTENDED_PILL) 14.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        AiChatBubbleVisual(
            style = style,
            bubbleSize = 48.dp,
        )
    }
}

private fun AiChatBubbleStyle.contentDescriptionResId(): Int = when (this) {
    AiChatBubbleStyle.TERMINAL_SPARK -> R.string.cd_ai_bubble_style_terminal
    AiChatBubbleStyle.SPARK_COOKIE -> R.string.cd_ai_bubble_style_cookie
    AiChatBubbleStyle.AGENT_HEAD -> R.string.cd_ai_bubble_style_agent
    AiChatBubbleStyle.LAYERED_PULSE -> R.string.cd_ai_bubble_style_layered
    AiChatBubbleStyle.EXTENDED_PILL -> R.string.cd_ai_bubble_style_extended
}
