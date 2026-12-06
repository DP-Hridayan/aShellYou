@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.internetadb.presentation.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.card.cardPressRotation
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.theme.CustomCardShape
import `in`.hridayan.ashell.core.presentation.utils.syncedRotationAndScale
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec

@Composable
internal fun HoldableHintCard(
    rows: List<Pair<Int, String>>,
    modifier: Modifier = Modifier
) {
    CustomCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )
    ) {
        rows.forEachIndexed { index, (iconRes, text) ->
            val bottomPadding = if (index == rows.lastIndex) 15.dp else 12.dp
            val topPadding = if (index == 0) 15.dp else 0.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = bottomPadding),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    modifier = Modifier.cardPressRotation(),
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmallEmphasized
                )
            }
        }
    }
}

@Composable
internal fun CookieVerifiedBadge(
    isSuccess: Boolean,
    modifier: Modifier = Modifier
) {
    val (angle, scale) = syncedRotationAndScale()
    val container = if (isSuccess) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val content = if (isSuccess) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Spacer(
            modifier = Modifier
                .requiredSize(96.dp)
                .graphicsLayer {
                    rotationZ = angle()
                    scaleX = scale()
                    scaleY = scale()
                }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .clickable(onClick = withHaptic {})
                .background(container)
        )
        if (isSuccess) {
            Icon(
                painter = painterResource(R.drawable.ic_verified),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

@Composable
internal fun StatusPillChip(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onTertiaryContainer
) {
    CustomCard(
        modifier = modifier,
        shape = CustomCardShape(50),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        pressedCornerRadius = 8.dp
    ) {
        AutoResizeableText(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            text = text,
            style = MaterialTheme.typography.bodySmallEmphasized
        )
    }
}

@Composable
internal fun ConnectingSessionCard(
    sessionId: String,
    stepDescription: String,
    isStopping: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formattedId = InternetAdbInviteCodec.formatSessionId(sessionId)
    CustomCard(
        modifier = modifier,
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ContainedLoadingIndicator(modifier = Modifier.size(64.dp))
            Text(
                text = stringResource(R.string.internet_adb_connecting_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            if (formattedId.isNotBlank()) {
                Text(
                    text = stringResource(R.string.internet_adb_connecting_session, formattedId),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (stepDescription.isNotBlank()) {
                Text(
                    text = stepDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.cancel),
                isBusy = isStopping,
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun HostingStartingCard(
    isStopping: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    CustomCard(
        modifier = modifier,
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ContainedLoadingIndicator(modifier = Modifier.size(64.dp))
            Text(
                text = stringResource(R.string.internet_adb_host_starting),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.cancel),
                isBusy = isStopping,
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun ModeBlockedCard(
    title: String,
    description: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    isSecondaryBusy: Boolean = false,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    CustomCard(
        modifier = modifier,
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield_lock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
            AutoResizeableText(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Button(
                    onClick = withHaptic { onPrimaryAction() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutoResizeableText(text = primaryActionLabel)
                }
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                StoppableOutlinedButton(
                    idleLabel = secondaryActionLabel,
                    isBusy = isSecondaryBusy,
                    style = StoppableOutlinedStyle.SURFACE_DISCONNECT,
                    onClick = onSecondaryAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

internal enum class StoppableOutlinedStyle {
    DEFAULT,
    SURFACE_DISCONNECT,
    PRIMARY_CONTAINER_DISCONNECT
}

@Composable
internal fun StoppableOutlinedButton(
    idleLabel: String,
    isBusy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: StoppableOutlinedStyle = StoppableOutlinedStyle.DEFAULT
) {
    val buttonEnabled = enabled && !isBusy
    val contentTint = when (style) {
        StoppableOutlinedStyle.DEFAULT -> null
        StoppableOutlinedStyle.SURFACE_DISCONNECT -> MaterialTheme.colorScheme.onSurface
        StoppableOutlinedStyle.PRIMARY_CONTAINER_DISCONNECT -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val colors = if (contentTint != null) {
        ButtonDefaults.outlinedButtonColors(contentColor = contentTint)
    } else {
        ButtonDefaults.outlinedButtonColors()
    }
    val border = if (contentTint != null) {
        BorderStroke(
            width = 1.dp,
            color = contentTint.copy(
                alpha = if (buttonEnabled) DISCONNECT_BORDER_ALPHA else DISABLED_BORDER_ALPHA
            )
        )
    } else {
        ButtonDefaults.outlinedButtonBorder(enabled = buttonEnabled)
    }
    val indicatorColor = contentTint ?: MaterialTheme.colorScheme.primary

    OutlinedButton(
        onClick = withHaptic(HapticFeedbackType.Reject) { onClick() },
        enabled = buttonEnabled,
        shapes = ButtonDefaults.shapes(),
        colors = colors,
        border = border,
        modifier = modifier
    ) {
        if (isBusy) {
            LoadingIndicator(
                modifier = Modifier.size(18.dp),
                color = indicatorColor
            )
            Spacer(modifier = Modifier.width(8.dp))
            AutoResizeableText(text = stringResource(R.string.internet_adb_disconnecting))
        } else {
            AutoResizeableText(text = idleLabel)
        }
    }
}

@Composable
internal fun ModeBlockedBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    CustomCard(
        modifier = modifier,
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield_lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

internal fun formatCountdownSeconds(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val mins = safe / SECONDS_PER_MINUTE
    val secs = safe % SECONDS_PER_MINUTE
    return "%02d:%02d".format(mins, secs)
}

private const val SECONDS_PER_MINUTE = 60L
private const val DISCONNECT_BORDER_ALPHA = 0.75f
private const val DISABLED_BORDER_ALPHA = 0.35f
