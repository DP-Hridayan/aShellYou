package `in`.hridayan.ashell.home.presentation.screens

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.FeatureConfig
import `in`.hridayan.ashell.core.common.LocalDialogManager
import `in`.hridayan.ashell.core.common.domain.model.localadb.LocalAdbWorkingMode
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission
import `in`.hridayan.ashell.core.presentation.components.button.IconWithTextButton
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.card.cardPressClip
import `in`.hridayan.ashell.core.presentation.components.card.cardPressRotation
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors
import `in`.hridayan.ashell.core.presentation.components.svg.vectors.appBranding
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.theme.CardCornerShape
import `in`.hridayan.ashell.core.presentation.theme.CustomCardShape
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.home.presentation.component.card.Android17AdbNoticeCard
import `in`.hridayan.ashell.home.presentation.component.card.InternetAdbCard
import `in`.hridayan.ashell.home.presentation.component.dialog.HomeDialogKey
import `in`.hridayan.ashell.home.presentation.component.dialog.RebootOptionsDialog
import `in`.hridayan.ashell.home.presentation.model.DeviceLinkStatus
import `in`.hridayan.ashell.home.presentation.model.InternetAdbCardStatus
import `in`.hridayan.ashell.home.presentation.model.PortForwardCardStatus
import `in`.hridayan.ashell.home.presentation.model.WifiAdbCardStatus

@Composable
fun HomeScreen(
    localAdbWorkingMode: Int = LocalAdbWorkingMode.BASIC,
    isLogcatRunning: Boolean = false,
    isUpdateAvailable: Boolean = false,
    showA17AdbNotice: Boolean = false,
    isAndroid17OrAbove: Boolean = LocalNetworkPermission.isRequired,
    onDismissA17AdbNotice: () -> Unit = {},
    portForwardStatus: PortForwardCardStatus = PortForwardCardStatus(),
    otgStatus: DeviceLinkStatus = DeviceLinkStatus.Idle,
    wifiAdbStatus: WifiAdbCardStatus = WifiAdbCardStatus(),
    internetAdbStatus: InternetAdbCardStatus = InternetAdbCardStatus(),
    fastbootStatus: DeviceLinkStatus = DeviceLinkStatus.Idle,
    sideloadStatus: DeviceLinkStatus = DeviceLinkStatus.Idle,
    onOtgClick: () -> Unit = {},
    onFastbootClick: () -> Unit = {},
    onWifiAdbClick: () -> Unit = {},
    onWifiAdbPairClick: () -> Unit = {},
    onInternetAdbSetupClick: () -> Unit = {},
    onInternetAdbHostClick: () -> Unit = onInternetAdbSetupClick,
    onInternetAdbShellClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onLocalAdbClick: () -> Unit = {},
    onLogcatClick: () -> Unit = {},
    onPortForwardClick: () -> Unit = {},
    onAiChatClick: () -> Unit = {},
    onSideloadClick: () -> Unit = {},
    onReboot: (Array<String>) -> Unit = {},
    onQsTilesClick: () -> Unit = {},
    onUpdateClick: () -> Unit = {},
    onHelpClick: () -> Unit = {}
) {
    val dialogManager = LocalDialogManager.current

    val onClickOtgAdbCard: () -> Unit = onOtgClick
    val onClickFastbootCard: () -> Unit = onFastbootClick

    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            val collapsedFraction = scrollBehavior.state.collapsedFraction
            val expandedBrandingScale = 1f
            val collapsedBrandingScale = 0.7f

            val brandingScale =
                lerp(expandedBrandingScale, collapsedBrandingScale, collapsedFraction)

            MediumTopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                title = {
                    Image(
                        modifier = Modifier.graphicsLayer {
                            scaleX = brandingScale
                            scaleY = brandingScale
                        },
                        imageVector = DynamicColorImageVectors.appBranding(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit
                    )
                },
                actions = {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AnimatedVisibility(
                            visible = isUpdateAvailable,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally(),
                        ) {
                            IconButton(
                                onClick = withHaptic {
                                    onUpdateClick()
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_mobile_arrow_down),
                                    contentDescription = stringResource(R.string.update_available),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        IconButton(
                            onClick = withHaptic {
                                onHelpClick()
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_help2),
                                contentDescription = stringResource(R.string.help),
                            )
                        }

                        IconButton(
                            onClick = withHaptic {
                                onSettingsClick()
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (FeatureConfig.isAiEnabled) {
                FloatingActionButton(
                    modifier = Modifier.padding(bottom = 20.dp),
                    onClick = withHaptic { onAiChatClick() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(
                        topStartPercent = 50,
                        topEndPercent = 50,
                        bottomStartPercent = 50,
                        bottomEndPercent = 5
                    )
                ) {
                    Icon(
                        modifier = Modifier.size(24.dp),
                        painter = painterResource(R.drawable.ic_help),
                        contentDescription = stringResource(R.string.adb_agent)
                    )
                }
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 25.dp)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = it
        ) {
            if (showA17AdbNotice) {
                item(key = "a17_adb_notice") {
                    Android17AdbNoticeCard(
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .animateItem(),
                        isAndroid17OrAbove = isAndroid17OrAbove,
                        onDismiss = onDismissA17AdbNotice
                    )
                }
            }

            item(key = "adb_header") {
                AutoResizeableText(
                    modifier = Modifier.padding(
                        top = 15.dp,
                        bottom = 5.dp,
                        start = 5.dp,
                        end = 5.dp
                    ),
                    text = stringResource(R.string.adb),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item(key = "adb_cards") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        LocalAdbCard(
                            modifier = Modifier.flex { grow(1f) },
                            enabledLocalAdbMode = localAdbWorkingMode,
                            onClick = withHaptic {
                                onLocalAdbClick()
                            }
                        )

                        OtgAdbCard(
                            modifier = Modifier.flex { grow(1f) },
                            status = otgStatus,
                            onClick = withHaptic { onClickOtgAdbCard() }
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WirelessDebuggingCard(
                            modifier = Modifier.fillMaxWidth(),
                            status = wifiAdbStatus,
                            onStartClick = withHaptic { onWifiAdbClick() },
                            onPairClick = onWifiAdbPairClick
                        )
                    }

                    InternetAdbCard(
                        modifier = Modifier.fillMaxWidth(),
                        status = internetAdbStatus,
                        onSetupClick = onInternetAdbSetupClick,
                        onHostClick = onInternetAdbHostClick,
                        onOpenShellClick = onInternetAdbShellClick
                    )
                }
            }

            item(key = "fastboot_header") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = 20.dp,
                            bottom = 5.dp,
                            start = 5.dp,
                            end = 5.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    AutoResizeableText(
                        modifier = Modifier.weight(1f, fill = false),
                        text = stringResource(R.string.fastboot_and_recovery),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    HomeBadge(
                        badgeText = stringResource(R.string.experimental),
                        badgeContainerColor = MaterialTheme.colorScheme.error,
                        badgeContentColor = MaterialTheme.colorScheme.onError,
                        borderEnabled = false
                    )
                }
            }

            item(key = "fastboot_cards") {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        direction(FlexDirection.Row)
                        wrap(FlexWrap.Wrap)
                        gap(10.dp)
                        alignItems(FlexAlignItems.Stretch)
                    }
                ) {
                    FastbootCard(
                        modifier = Modifier.flex { grow(1f) },
                        status = fastbootStatus,
                        onClick = onClickFastbootCard
                    )
                    AdbSideloadCard(
                        modifier = Modifier.flex { grow(1f) },
                        status = sideloadStatus,
                        onClick = onSideloadClick
                    )
                }
            }

            item(key = "utilities_header") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = 20.dp,
                            bottom = 5.dp,
                            start = 5.dp,
                            end = 5.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    AutoResizeableText(
                        modifier = Modifier.weight(1f, fill = false),
                        text = stringResource(R.string.utilities),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    HomeBadge(
                        badgeText = stringResource(R.string.experimental),
                        badgeContainerColor = MaterialTheme.colorScheme.error,
                        badgeContentColor = MaterialTheme.colorScheme.onError,
                        borderEnabled = false
                    )
                }
            }

            item(key = "utilities_cards") {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        direction(FlexDirection.Row)
                        wrap(FlexWrap.Wrap)
                        gap(10.dp)
                        alignItems(FlexAlignItems.Stretch)
                    }
                ) {
                    LogcatCard(
                        modifier = Modifier.flex { grow(1f) },
                        isRunning = isLogcatRunning,
                        onClick = onLogcatClick
                    )

                    PortForwardCard(
                        modifier = Modifier.flex { grow(1f) },
                        status = portForwardStatus,
                        onClick = onPortForwardClick
                    )

                    QsTilesCard(
                        modifier = Modifier.flex { grow(1f) },
                        onClick = onQsTilesClick
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    when (dialogManager.activeDialog) {
        HomeDialogKey.RebootOptions -> RebootOptionsDialog(
            onDismiss = { dialogManager.dismiss() },
            onReboot = onReboot
        )

        else -> dialogManager.dismiss()
    }
}

@Composable
private fun LocalAdbCard(
    modifier: Modifier = Modifier,
    enabledLocalAdbMode: Int = LocalAdbWorkingMode.BASIC,
    onClick: () -> Unit
) {
    val workingModeText = when (enabledLocalAdbMode) {
        LocalAdbWorkingMode.BASIC -> stringResource(R.string.basic_shell)
        LocalAdbWorkingMode.SHIZUKU -> stringResource(R.string.shizuku)
        LocalAdbWorkingMode.ROOT -> stringResource(R.string.root)
        LocalAdbWorkingMode.TCPIP -> stringResource(R.string.tcpip_mode)
        else -> stringResource(R.string.none)
    }

    NavItemCompactCard(
        modifier = modifier,
        title = stringResource(R.string.local_adb),
        description = workingModeText,
        leadingIcon = {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_adb),
                contentDescription = null,
                tint = it
            )
        },
        badgeText = stringResource(R.string.this_device),
        onClick = onClick,
    )
}

@Composable
private fun OtgAdbCard(
    modifier: Modifier = Modifier,
    status: DeviceLinkStatus = DeviceLinkStatus.Idle,
    onClick: () -> Unit = {}
) {
    NavItemCompactCard(
        modifier = modifier,
        title = stringResource(R.string.adb_via_otg),
        description = status.label(),
        leadingIcon = {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_otg),
                contentDescription = null,
                tint = it
            )
        },
        badgeText = stringResource(R.string.other_device),
        iconContainerColor = MaterialTheme.colorScheme.tertiary,
        iconContentColor = MaterialTheme.colorScheme.onTertiary,
        onClick = onClick,
    )
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun WirelessDebuggingCard(
    modifier: Modifier = Modifier,
    status: WifiAdbCardStatus = WifiAdbCardStatus(),
    onStartClick: () -> Unit,
    onPairClick: () -> Unit
) {
    HomeNavItemCard(
        modifier = modifier,
        title = stringResource(R.string.adb_via_wireless_debugging),
        description = status.label(),
        leadingIcon = { tint ->
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_wireless),
                contentDescription = null,
                tint = tint
            )
        },
        clickable = false,
        badges = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeBadge(badgeText = stringResource(R.string.this_device))

                HomeBadge(badgeText = stringResource(R.string.other_device))
            }
        },
        buttons = {
            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    direction(FlexDirection.Row)
                    wrap(FlexWrap.Wrap)
                    gap(10.dp)
                    alignItems(FlexAlignItems.Stretch)
                }
            ) {
                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_pair),
                    text = stringResource(R.string.pair),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    contentDescription = null,
                    onClick = withHaptic {
                        onPairClick()
                    }
                )

                IconWithTextButton(
                    modifier = Modifier.flex { grow(1f) },
                    icon = painterResource(R.drawable.ic_play),
                    text = stringResource(R.string.start),
                    contentDescription = null,
                    onClick = withHaptic { onStartClick() }
                )

                /* OutlinedIconButtonWithText(
                     modifier = Modifier.flex { grow(1f) },
                     text = stringResource(R.string.instructions),
                     painter = painterResource(R.drawable.ic_open_in_new),
                     onClick = withHaptic {
                         UrlUtils.openUrl(
                             url = URL_WIRELESS_DEBUGGING_INSTRUCTIONS,
                             context = context
                         )
                     })*/
            }
        }
    )
}

@Composable
private fun FastbootCard(
    modifier: Modifier = Modifier,
    status: DeviceLinkStatus = DeviceLinkStatus.Idle,
    onClick: () -> Unit = {}
) {
    NavItemCompactCard(
        modifier = modifier,
        title = stringResource(R.string.fastboot),
        description = status.label(),
        leadingIcon = {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_flash_on),
                contentDescription = null,
                tint = it
            )
        },
        badgeText = stringResource(R.string.other_device),
        onClick = withHaptic { onClick() }
    )
}

@Composable
fun AdbSideloadCard(
    modifier: Modifier = Modifier,
    status: DeviceLinkStatus = DeviceLinkStatus.Idle,
    onClick: () -> Unit = {}
) {
    NavItemCompactCard(
        modifier = modifier,
        title = stringResource(R.string.adb_sideload),
        description = status.label(),
        leadingIcon = {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_mobile_arrow_down),
                contentDescription = null,
                tint = it
            )
        },
        badgeText = stringResource(R.string.other_device),
        iconContainerColor = MaterialTheme.colorScheme.tertiary,
        iconContentColor = MaterialTheme.colorScheme.onTertiary,
        onClick = withHaptic { onClick() }
    )
}

@Composable
fun LogcatCard(
    modifier: Modifier = Modifier,
    isRunning: Boolean = false,
    shape: CustomCardShape = CardCornerShape.SINGLE_CARD,
    onClick: () -> Unit
) {
    val cardColors = if (isRunning) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    }

    HomeNavItemCard(
        modifier = modifier,
        shape = shape,
        title = stringResource(R.string.logcat),
        description = stringResource(R.string.des_logcat),
        leadingIcon = { tint ->
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_bug),
                contentDescription = null,
                tint = tint
            )
        },
        cardColors = cardColors,
        onClick = withHaptic { onClick() },
        badges = {
            if (isRunning) {
                HomeBadge(
                    badgeText = stringResource(R.string.running),
                    badgeContainerColor = MaterialTheme.colorScheme.primary,
                    badgeContentColor = MaterialTheme.colorScheme.onPrimary,
                    borderEnabled = false,
                )
            }
        }
    )
}

@Composable
fun PortForwardCard(
    modifier: Modifier = Modifier,
    status: PortForwardCardStatus = PortForwardCardStatus(),
    shape: CustomCardShape = CardCornerShape.SINGLE_CARD,
    onClick: () -> Unit
) {
    val isRunning = status.runningCount > 0
    val cardColors = if (isRunning) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    }

    HomeNavItemCard(
        modifier = modifier,
        shape = shape,
        title = stringResource(R.string.port_forwarding),
        description = portForwardDescription(status),
        leadingIcon = { tint ->
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_port_forward),
                contentDescription = null,
                tint = tint
            )
        },
        cardColors = cardColors,
        onClick = withHaptic { onClick() },
        badges = { PortForwardBadges(status) }
    )
}

@Composable
private fun portForwardDescription(status: PortForwardCardStatus): String {
    if (status.runningNames.isEmpty()) return stringResource(R.string.des_port_forwarding)
    val shown =
        status.runningNames.take(PORT_FORWARD_NAMES_SHOWN).joinToString(PORT_FORWARD_NAME_SEPARATOR)
    val hidden = status.runningNames.size - PORT_FORWARD_NAMES_SHOWN
    return if (hidden > 0) stringResource(
        R.string.port_forward_names_and_more,
        shown,
        hidden
    ) else shown
}

@Composable
private fun PortForwardBadges(status: PortForwardCardStatus) {
    if (status.runningCount == 0 && !status.needsAttention) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status.runningCount > 0) {
            HomeBadge(
                badgeText = pluralStringResource(
                    R.plurals.port_forward_running_count,
                    status.runningCount,
                    status.runningCount
                ),
                badgeContainerColor = MaterialTheme.colorScheme.primary,
                badgeContentColor = MaterialTheme.colorScheme.onPrimary,
                borderEnabled = false,
            )
        }
        if (status.needsAttention) {
            HomeBadge(
                badgeText = stringResource(R.string.needs_attention),
                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                badgeContentColor = MaterialTheme.colorScheme.onErrorContainer,
                borderEnabled = false,
            )
        }
    }
}

private const val PORT_FORWARD_NAMES_SHOWN = 2
private const val PORT_FORWARD_NAME_SEPARATOR = ", "

@Composable
fun QsTilesCard(
    modifier: Modifier = Modifier,
    shape: CustomCardShape = CardCornerShape.SINGLE_CARD,
    onClick: () -> Unit
) {
    HomeNavItemCard(
        modifier = modifier,
        shape = shape,
        title = stringResource(R.string.qs_tiles),
        description = stringResource(R.string.des_qs_tiles),
        leadingIcon = { tint ->
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_dashboard),
                contentDescription = null,
                tint = tint
            )
        },
        onClick = withHaptic { onClick() }
    )
}

@Composable
private fun NavItemCompactCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    enabled: Boolean = true,
    title: String,
    description: String,
    leadingIcon: @Composable (Color) -> Unit = {},
    trailingIcon: @Composable () -> Unit = {},
    cardColors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ),
    iconContainerColor: Color = MaterialTheme.colorScheme.primary,
    iconContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    badgeContainerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onSurface,
    badgeText: String = "",
) {
    CustomCard(
        modifier = modifier,
        colors = cardColors,
        onClick = onClick,
        clickable = enabled
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .cardPressRotation()
                        .cardPressClip(CircleShape)
                        .background(iconContainerColor)
                        .padding(5.dp),
                ) {
                    leadingIcon(iconContentColor)
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    fontWeight = FontWeight.SemiBold,
                    color = cardColors.contentColor
                )

                trailingIcon()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(iconContainerColor)
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = cardColors.contentColor
                )
            }

            HomeBadge(
                badgeText = badgeText,
                badgeContainerColor = badgeContainerColor,
                badgeContentColor = badgeContentColor
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NavItemCompactCardPreview() {
    NavItemCompactCard(
        title = "Local ADB",
        description = "Shizuku",
        leadingIcon = {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_adb),
                contentDescription = null,
                tint = it
            )
        }
    )
}

@Composable
internal fun HomeNavItemCard(
    modifier: Modifier = Modifier,
    shape: CustomCardShape = CardCornerShape.SINGLE_CARD,
    onClick: () -> Unit = {},
    clickable: Boolean = true,
    title: String,
    description: String,
    leadingIcon: @Composable (Color) -> Unit = {},
    trailingIcon: @Composable () -> Unit = {},
    cardColors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ),
    iconContainerColor: Color = MaterialTheme.colorScheme.primary,
    iconContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    badges: @Composable () -> Unit = {},
    buttons: @Composable () -> Unit = {},
) {
    CustomCard(
        modifier = modifier,
        shape = shape,
        colors = cardColors,
        onClick = onClick,
        clickable = clickable
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .cardPressRotation()
                        .cardPressClip(CircleShape)
                        .background(iconContainerColor)
                        .padding(5.dp),
                ) {
                    leadingIcon(iconContentColor)
                }

                Text(
                    modifier = Modifier.weight(1f),
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    fontWeight = FontWeight.SemiBold,
                    color = cardColors.contentColor
                )

                trailingIcon()
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = cardColors.contentColor
            )

            badges()
            buttons()
        }
    }
}

@Composable
internal fun HomeBadge(
    modifier: Modifier = Modifier,
    badgeText: String,
    badgeContainerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderEnabled: Boolean = true
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(badgeContainerColor)
            .then(
                if (borderEnabled) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(50)
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            color = badgeContentColor
        )
    }
}

@Composable
private fun DeviceLinkStatus.label(): String = when (this) {
    DeviceLinkStatus.Idle -> stringResource(R.string.not_connected)
    DeviceLinkStatus.Connecting -> stringResource(R.string.connecting)
    is DeviceLinkStatus.Connected -> stringResource(
        R.string.status_with_detail,
        stringResource(R.string.connected),
        deviceName
    )
}

@Composable
private fun WifiAdbCardStatus.label(): String = when (link) {
    DeviceLinkStatus.Idle -> stringResource(R.string.adb_via_wireless_debugging_summary)
    DeviceLinkStatus.Connecting -> link.label()
    is DeviceLinkStatus.Connected -> stringResource(
        R.string.status_with_device_and_mode,
        stringResource(R.string.connected),
        link.deviceName,
        stringResource(if (isOwnDevice) R.string.this_device else R.string.other_device)
    )
}

@Suppress("SameParameterValue")
private fun lerp(startValue: Float, endValue: Float, fraction: Float): Float {
    return startValue + fraction * (endValue - startValue)
}
