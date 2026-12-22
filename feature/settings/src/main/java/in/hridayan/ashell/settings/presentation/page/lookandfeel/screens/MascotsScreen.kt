@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.navigateBack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.InteractiveAdbMascot
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.MascotConfig
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotController
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotConfig
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotReducedMotion
import `in`.hridayan.ashell.core.presentation.components.scaffold.AppScaffold
import `in`.hridayan.ashell.core.presentation.provider.RadioGroupOptionsProvider
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.settingsgraph.ui.SettingsColumn

@Composable
fun MascotsScreen(modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    val hapticsEnabled = LocalSettings.current[SettingsKeys.HapticsAndVibration]
    val config = rememberMascotConfig()
    val reducedMotion = rememberMascotReducedMotion(config)
    val listState = rememberLazyListState()
    val topAppBarState = rememberTopAppBarState()

    AppScaffold(
        onNavigateBack = { navController.navigateBack() },
        modifier = modifier,
        listState = listState,
        topAppBarState = topAppBarState,
        topBarTitle = stringResource(R.string.mascots),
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
                item(key = "mascot_preview") {
                    MascotPreviewHeader(
                        config = config,
                        reducedMotion = reducedMotion,
                        hapticsEnabled = hapticsEnabled,
                    )
                }

                group {
                    switchItem(SettingsKeys.MascotsEnabled) {
                        title(R.string.mascot_show_app_wide)
                        description(R.string.des_mascot_show_app_wide)
                        icon(R.drawable.ic_smart_toy)
                    }
                }

                group(R.string.mascot_where_to_show) {
                    switchItem(SettingsKeys.MascotHeroEnabled) {
                        title(R.string.mascot_hero_about)
                        description(R.string.des_mascot_hero_about)
                        icon(Icons.Rounded.Info)
                        enabled { config.enabled }
                    }
                    switchItem(SettingsKeys.MascotShellEnabled) {
                        title(R.string.mascot_shell_screens)
                        description(R.string.des_mascot_shell_screens)
                        icon(Icons.Rounded.Terminal)
                        enabled { config.enabled }
                    }
                    switchItem(SettingsKeys.MascotAiEnabled) {
                        title(R.string.mascot_ai_chat)
                        description(R.string.des_mascot_ai_chat)
                        icon(Icons.Rounded.AutoAwesome)
                        enabled { config.enabled }
                    }
                }

                group(R.string.behavior) {
                    switchItem(SettingsKeys.MascotInteractionsEnabled) {
                        title(R.string.mascot_touch_interactions)
                        description(R.string.des_mascot_touch_interactions)
                        icon(Icons.Rounded.TouchApp)
                        enabled { config.enabled }
                    }
                    switchItem(SettingsKeys.MascotIdleAnimationsEnabled) {
                        title(R.string.mascot_idle_animations)
                        description(R.string.des_mascot_idle_animations)
                        icon(R.drawable.ic_smart_toy)
                        enabled { config.enabled }
                    }
                }

                group(R.string.mascot_motion_mode) {
                    radioGroupItem(SettingsKeys.MascotMotionMode) {
                        options(RadioGroupOptionsProvider.mascotMotionModeOptions)
                        enabled { config.enabled }
                    }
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
private fun MascotPreviewHeader(
    config: MascotConfig,
    reducedMotion: Boolean,
    hapticsEnabled: Boolean,
) {
    val controller = remember(reducedMotion, config.idleAnimationsEnabled) {
        val pool = if (config.idleAnimationsEnabled) AdbMascotClip.defaultIdlePool else emptyList()
        AdbMascotController(idlePool = pool, reducedMotion = reducedMotion)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            InteractiveAdbMascot(
                modifier = Modifier.size(124.dp),
                controller = controller,
                enableHaptics = hapticsEnabled,
                enableInteractions = config.interactionsEnabled,
            )
        }
        Text(
            text = stringResource(
                if (config.enabled) R.string.mascot_preview_caption else R.string.mascot_disabled_preview,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
