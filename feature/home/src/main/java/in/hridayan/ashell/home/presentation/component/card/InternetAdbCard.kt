package `in`.hridayan.ashell.home.presentation.component.card

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.button.IconWithTextButton
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.home.presentation.model.DeviceLinkStatus
import `in`.hridayan.ashell.home.presentation.model.InternetAdbCardStatus
import `in`.hridayan.ashell.home.presentation.screens.HomeBadge
import `in`.hridayan.ashell.home.presentation.screens.HomeNavItemCard

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InternetAdbCard(
    status: InternetAdbCardStatus,
    onSetupClick: () -> Unit,
    onOpenShellClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHostClick: () -> Unit = onSetupClick
) {
    val isConnected = status.link is DeviceLinkStatus.Connected

    HomeNavItemCard(
        modifier = modifier,
        title = stringResource(R.string.internet_adb),
        description = internetStatusSubtitle(status),
        leadingIcon = { tint ->
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_cell_tower),
                contentDescription = null,
                tint = tint
            )
        },
        trailingIcon = {
            if (status.link == DeviceLinkStatus.Connecting) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
            }
        },
        clickable = false,
        badges = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeBadge(badgeText = stringResource(R.string.internet_adb_badge_remote_control))
                HomeBadge(badgeText = stringResource(R.string.internet_adb_badge_remote_host))
                HomeBadge(
                    badgeText = stringResource(R.string.experimental),
                    badgeContainerColor = MaterialTheme.colorScheme.error,
                    badgeContentColor = MaterialTheme.colorScheme.onError,
                    borderEnabled = false
                )
            }
        },
        buttons = {
            InternetAdbCardButtons(
                isConnected = isConnected,
                isHosting = status.isHosting,
                onSetupClick = onSetupClick,
                onHostClick = onHostClick,
                onOpenShellClick = onOpenShellClick
            )
        }
    )
}

@Composable
private fun InternetAdbCardButtons(
    isConnected: Boolean,
    isHosting: Boolean,
    onSetupClick: () -> Unit,
    onHostClick: () -> Unit,
    onOpenShellClick: () -> Unit
) {
    FlexBox(
        modifier = Modifier.fillMaxWidth(),
        config = {
            direction(FlexDirection.Row)
            wrap(FlexWrap.Wrap)
            gap(10.dp)
            alignItems(FlexAlignItems.Stretch)
        }
    ) {
        when {
            isConnected -> {
                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_cloud_done),
                    text = stringResource(R.string.manage),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    onClick = withHaptic { onSetupClick() }
                )
                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_terminal),
                    text = stringResource(R.string.internet_adb_open_shell),
                    onClick = withHaptic { onOpenShellClick() }
                )
            }

            isHosting -> IconWithTextButton(
                modifier = Modifier.flex { grow(1f) },
                icon = painterResource(R.drawable.ic_wifi_tethering),
                text = stringResource(R.string.internet_adb_action_host),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                ),
                onClick = withHaptic { onHostClick() }
            )

            else -> {
                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_wifi_tethering),
                    text = stringResource(R.string.internet_adb_action_host),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    onClick = withHaptic { onHostClick() }
                )
                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_play),
                    text = stringResource(R.string.connect),
                    onClick = withHaptic { onSetupClick() }
                )
            }
        }
    }
}

@Composable
private fun internetStatusSubtitle(status: InternetAdbCardStatus): String = when (val link = status.link) {
    is DeviceLinkStatus.Connected -> {
        val pathSuffix = status.transportLabel.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
        stringResource(R.string.status_with_detail, stringResource(R.string.connected), "${link.deviceName}$pathSuffix")
    }

    DeviceLinkStatus.Connecting -> stringResource(R.string.connecting)
    DeviceLinkStatus.Idle -> when {
        status.isHosting && status.hostControllerName.isNotBlank() -> stringResource(
            R.string.internet_adb_service_host_connected,
            status.hostControllerName,
            status.transportLabel.ifBlank { "Relay" }
        )

        status.isHosting && status.hostSessionId.isNotBlank() ->
            stringResource(R.string.internet_adb_service_host_waiting, status.hostSessionId)

        status.isHosting -> stringResource(R.string.internet_adb_service_host_title)
        else -> stringResource(R.string.internet_adb_desc)
    }
}
