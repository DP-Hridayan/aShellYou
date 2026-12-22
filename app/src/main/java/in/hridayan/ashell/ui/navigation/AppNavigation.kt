package `in`.hridayan.ashell.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDeepLink
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import `in`.hridayan.ashell.adbsideload.presentation.screens.AdbSideloadScreen
import `in`.hridayan.ashell.ai.presentation.screens.AiChatScreen
import `in`.hridayan.ashell.ai.presentation.screens.AiModelsScreen
import `in`.hridayan.ashell.ai.presentation.screens.CloudModelsScreen
import `in`.hridayan.ashell.commandexamples.presentation.screens.CommandExamplesScreen
import `in`.hridayan.ashell.core.common.LocalAnimatedContentScope
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.SharedTextHolder
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.AppDeeplinkHolder
import `in`.hridayan.ashell.core.navigation.AppDeeplinkHolder.DeeplinkDestination
import `in`.hridayan.ashell.core.navigation.InternetAdbDeeplinkHolder
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.navigation.predictiveEnter
import `in`.hridayan.ashell.core.navigation.predictiveExit
import `in`.hridayan.ashell.core.navigation.slideFadeInFromLeft
import `in`.hridayan.ashell.core.navigation.slideFadeInFromRight
import `in`.hridayan.ashell.core.navigation.slideFadeOutToLeft
import `in`.hridayan.ashell.core.navigation.slideFadeOutToRight
import `in`.hridayan.ashell.crashreporter.presentation.screens.CrashDetailsScreen
import `in`.hridayan.ashell.crashreporter.presentation.screens.CrashHistoryScreen
import `in`.hridayan.ashell.guides.presentation.screens.GuidesScreen
import `in`.hridayan.ashell.internetadb.presentation.component.InternetAdbDisconnectedDialog
import `in`.hridayan.ashell.internetadb.presentation.screens.InternetAdbSetupScreen
import `in`.hridayan.ashell.logcat.presentation.screens.LogcatFilterEditorScreen
import `in`.hridayan.ashell.logcat.presentation.screens.LogcatScreen
import `in`.hridayan.ashell.mirror.presentation.screens.MirrorScreen
import `in`.hridayan.ashell.onboarding.presentation.screens.OnboardingScreen
import `in`.hridayan.ashell.portforward.presentation.screens.PortForwardSettingsScreen
import `in`.hridayan.ashell.portforward.presentation.screens.PortsScreen
import `in`.hridayan.ashell.portforward.presentation.screens.TunnelEditorScreen
import `in`.hridayan.ashell.qstiles.presentation.screen.CreateTileScreen
import `in`.hridayan.ashell.qstiles.presentation.screen.TileDashBoardScreen
import `in`.hridayan.ashell.settings.presentation.page.about.screens.AboutScreen
import `in`.hridayan.ashell.settings.presentation.page.autoupdate.screens.AutoUpdateScreen
import `in`.hridayan.ashell.settings.presentation.page.backup.screens.BackupAndRestoreScreen
import `in`.hridayan.ashell.settings.presentation.page.backup.screens.BackupSchedulerScreen
import `in`.hridayan.ashell.settings.presentation.page.behavior.screens.BehaviorScreen
import `in`.hridayan.ashell.settings.presentation.page.changelog.screens.ChangelogScreen
import `in`.hridayan.ashell.settings.presentation.page.contributors.screens.ContributorsScreen
import `in`.hridayan.ashell.settings.presentation.page.contributors.screens.TranslatorsScreen
import `in`.hridayan.ashell.settings.presentation.page.languages.screens.LanguagesScreen
import `in`.hridayan.ashell.settings.presentation.page.licenses.screens.LicensesScreen
import `in`.hridayan.ashell.settings.presentation.page.logsandconfiguration.screens.LogsAndConfigurationScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.AiChatBubbleScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.DarkThemeScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.EditColorSchemeScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.GenerateColorSchemeScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.LookAndFeelScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.MascotsScreen
import `in`.hridayan.ashell.settings.presentation.page.lookandfeel.screens.UiScaleScreen
import `in`.hridayan.ashell.settings.presentation.page.mainscreen.screen.SettingsScreen
import `in`.hridayan.ashell.settings.presentation.page.privacyandsecurity.screens.PrivacySecurityScreen
import `in`.hridayan.ashell.settings.presentation.page.privacypolicy.screens.PrivacyPolicyScreen
import `in`.hridayan.ashell.settings.presentation.page.search.screens.SettingsSearchScreen
import `in`.hridayan.ashell.settings.presentation.page.termsofservice.screens.TermsOfServiceScreen
import `in`.hridayan.ashell.settings.presentation.viewmodel.SettingsViewModel
import `in`.hridayan.ashell.shell.fastboot.presentation.screens.FastbootScreen
import `in`.hridayan.ashell.shell.file_browser.presentation.screens.FileBrowserScreen
import `in`.hridayan.ashell.shell.internetadbshell.presentation.screens.InternetAdbShellScreen
import `in`.hridayan.ashell.shell.local_adb_shell.presentation.screens.LocalAdbScreen
import `in`.hridayan.ashell.shell.otg_adb_shell.presentation.screens.OtgAdbScreen
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.screens.PairingOtherDeviceScreen
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.screens.PairingOwnDeviceScreen
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.screens.WifiAdbScreen
import `in`.hridayan.ashell.ui.home.HomeRoute
import `in`.hridayan.settingsgraph.ui.LocalSettingGraphState
import `in`.hridayan.settingsgraph.ui.SettingGraphState
import `in`.hridayan.settingsgraph.ui.rememberSettingsGraphState
import kotlinx.serialization.serializer
import kotlin.reflect.KType

@Composable
fun AppNavigation(
    isFirstLaunch: Boolean = false,
    defaultLaunchIsLocalAdb: Boolean = false,
    isUpdateAvailable: Boolean = false,
    onUpdateClick: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val navDeepLinkViewModel: NavDeepLinkViewModel = hiltViewModel()
    val prefs = settingsViewModel.preferences.collectAsState(initial = emptyPreferences())

    val settingsGraphState = rememberSettingsGraph(prefs, settingsViewModel)

    CompositionLocalProvider(
        LocalSettingGraphState provides settingsGraphState,
        LocalNavController provides navController,
    ) {
        LaunchedEffect(navController) {
            AppDeeplinkHolder.navigationEvents.collect { destination ->
                val route = getNavRouteFromDeepLinkDestination(destination)
                navigateDeepLink(route, navController)
            }
        }

        LaunchedEffect(navController) {
            InternetAdbDeeplinkHolder.pendingInvite.collect { payload ->
                if (payload != null) {
                    InternetAdbDeeplinkHolder.consumeInvite(payload.eventId)
                    navController.navigate(
                        NavRoutes.InternetAdbSetupScreen(
                            inviteFragment = payload.fragment,
                            inviteEventId = payload.eventId
                        )
                    ) {
                        popUpTo<NavRoutes.InternetAdbSetupScreen> { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }

        NavHost(
            navController = navController,
            startDestination = if (isFirstLaunch) {
                NavRoutes.OnboardingScreen
            } else if (defaultLaunchIsLocalAdb || SharedTextHolder.text != null) {
                NavRoutes.LocalAdbScreen
            } else {
                NavRoutes.HomeScreen
            },
            enterTransition = { slideFadeInFromRight() },
            exitTransition = { slideFadeOutToLeft() },
            popEnterTransition = { slideFadeInFromLeft() },
            popExitTransition = { slideFadeOutToRight() },
            predictivePopEnterTransition = { predictiveEnter() },
            predictivePopExitTransition = { predictiveExit() }
        ) {
            composable<NavRoutes.OnboardingScreen> {
                OnboardingScreen()
            }

            composable<NavRoutes.HomeScreen>(
                enterTransition = {
                    if (initialState.destination.route?.contains(serializer<NavRoutes.LocalAdbScreen>().descriptor.serialName) == true) {
                        slideFadeInFromLeft()
                    } else {
                        slideFadeInFromRight()
                    }
                },
                popEnterTransition = { slideFadeInFromLeft() }
            ) {
                HomeRoute(
                    isUpdateAvailable = isUpdateAvailable,
                    onUpdateClick = onUpdateClick,
                )
            }

            composable<NavRoutes.SettingsScreen> {
                SettingsScreen()
            }

            composable<NavRoutes.LookAndFeelScreen> {
                LookAndFeelScreen()
            }

            composable<NavRoutes.MascotsScreen> {
                MascotsScreen()
            }

            composable<NavRoutes.AiChatBubbleScreen> {
                AiChatBubbleScreen()
            }

            composable<NavRoutes.DarkThemeScreen> {
                DarkThemeScreen()
            }

            composable<NavRoutes.UiScaleScreen> {
                UiScaleScreen()
            }

            composable<NavRoutes.BehaviorScreen> {
                BehaviorScreen()
            }

            composable<NavRoutes.LogsAndConfigurationScreen> {
                LogsAndConfigurationScreen()
            }

            composable<NavRoutes.AboutScreen> {
                AboutScreen()
            }

            composable<NavRoutes.CommandExamplesScreen> {
                CommandExamplesScreen()
            }

            composable<NavRoutes.GuidesScreen> {
                GuidesScreen()
            }

            composable<NavRoutes.TranslatorsScreen> {
                TranslatorsScreen()
            }

            composable<NavRoutes.ContributorsScreen> {
                ContributorsScreen()
            }

            composable<NavRoutes.ChangelogScreen> {
                ChangelogScreen()
            }

            composable<NavRoutes.SettingsSearchScreen> {
                SettingsSearchScreen()
            }

            composable<NavRoutes.LanguagesScreen> {
                LanguagesScreen()
            }

            composable<NavRoutes.LicensesScreen> {
                LicensesScreen()
            }

            composable<NavRoutes.PrivacyPolicyScreen> {
                PrivacyPolicyScreen()
            }

            composable<NavRoutes.TermsOfServiceScreen> {
                TermsOfServiceScreen()
            }

            animatedComposable<NavRoutes.CrashHistoryScreen> {
                CrashHistoryScreen()
            }

            animatedComposable<NavRoutes.CrashDetailsScreen> {
                CrashDetailsScreen()
            }

            composable<NavRoutes.AutoUpdateScreen> {
                AutoUpdateScreen()
            }

            composable<NavRoutes.PrivacySecurityScreen> {
                PrivacySecurityScreen()
            }

            composable<NavRoutes.BackupAndRestoreScreen> {
                BackupAndRestoreScreen()
            }

            composable<NavRoutes.BackupSchedulerScreen> {
                BackupSchedulerScreen()
            }

            composable<NavRoutes.LocalAdbScreen>(
                exitTransition = {
                    if (targetState.destination.route?.contains(serializer<NavRoutes.HomeScreen>().descriptor.serialName) == true) {
                        slideFadeOutToRight()
                    } else {
                        slideFadeOutToLeft()
                    }
                },
                popExitTransition = { slideFadeOutToRight() }
            ) {
                val isRoot = navController.previousBackStackEntry == null

                BackHandler(enabled = isRoot) {
                    navController.navigate(NavRoutes.HomeScreen) {
                        popUpTo(NavRoutes.LocalAdbScreen) { inclusive = true }
                    }
                }

                LocalAdbScreen()
            }

            composable<NavRoutes.OtgAdbScreen> {
                OtgAdbScreen()
            }

            composable<NavRoutes.FastbootScreen> {
                FastbootScreen()
            }

            composable<NavRoutes.AdbSideloadScreen> {
                AdbSideloadScreen()
            }

            composable<NavRoutes.PairingOwnDeviceScreen> { backStackEntry ->
                val route = backStackEntry.toRoute<NavRoutes.PairingOwnDeviceScreen>()
                PairingOwnDeviceScreen(
                    enableTcpIpAfterPairing = route.enableTcpIpAfterPairing,
                    returnToHost = route.returnToHost
                )
            }

            composable<NavRoutes.PairingOtherDeviceScreen> {
                PairingOtherDeviceScreen()
            }

            composable<NavRoutes.WifiAdbScreen> {
                WifiAdbScreen()
            }

            composable<NavRoutes.InternetAdbSetupScreen> { backStackEntry ->
                val route = backStackEntry.toRoute<NavRoutes.InternetAdbSetupScreen>()
                InternetAdbSetupScreen(
                    initialInviteFragment = route.inviteFragment,
                    initialInviteEventId = route.inviteEventId,
                    initialTabName = route.initialTab,
                    onNavigateBack = { navController.popBackStack() },
                    onUseWirelessDebugging = {
                        navController.navigate(
                            NavRoutes.PairingOwnDeviceScreen(
                                enableTcpIpAfterPairing = true,
                                returnToHost = true
                            )
                        )
                    },
                    onOpenRemoteShell = {
                        navController.navigate(NavRoutes.InternetAdbShellScreen) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable<NavRoutes.InternetAdbShellScreen> {
                InternetAdbShellScreen()
            }

            composable<NavRoutes.FileBrowserScreen> { backStackEntry ->
                val route = backStackEntry.toRoute<NavRoutes.FileBrowserScreen>()
                FileBrowserScreen(
                    deviceAddress = route.deviceAddress,
                    connectionMode = route.connectionMode,
                    isOwnDevice = route.isOwnDevice
                )
            }

            composable<NavRoutes.MirrorScreen> {
                MirrorScreen()
            }

            composable<NavRoutes.TileDashboardScreen> {
                TileDashBoardScreen()
            }

            composable<NavRoutes.CreateTileScreen> {
                CreateTileScreen()
            }

            composable<NavRoutes.LogcatScreen> {
                LogcatScreen(navController = navController)
            }

            composable<NavRoutes.LogcatFilterEditorScreen> {
                LogcatFilterEditorScreen()
            }

            composable<NavRoutes.AiModelsScreen> {
                AiModelsScreen()
            }

            composable<NavRoutes.CloudModelsScreen> {
                CloudModelsScreen()
            }

            composable<NavRoutes.GenerateColorSchemeScreen> {
                GenerateColorSchemeScreen()
            }

            composable<NavRoutes.EditColorSchemeScreen> { backStackEntry ->
                val route = backStackEntry.toRoute<NavRoutes.EditColorSchemeScreen>()
                EditColorSchemeScreen(themeId = route.themeId)
            }

            composable<NavRoutes.AiChatScreen> {
                AiChatScreen()
            }

            composable<NavRoutes.PortsScreen> {
                PortsScreen()
            }

            composable<NavRoutes.TunnelEditorScreen> {
                TunnelEditorScreen()
            }

            composable<NavRoutes.PortForwardSettingsScreen> {
                PortForwardSettingsScreen()
            }
        }

        InternetAdbDisconnectDialogHost(
            navController = navController,
            internetAdbRepository = navDeepLinkViewModel.internetAdbRepository
        )
    }
}

@Composable
private fun InternetAdbDisconnectDialogHost(
    navController: NavHostController,
    internetAdbRepository: InternetAdbRepository
) {
    val internetAdbState by internetAdbRepository.state.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isOnInternetAdbMirror = backStackEntry
        ?.takeIf { it.destination.hasRoute<NavRoutes.MirrorScreen>() }
        ?.toRoute<NavRoutes.MirrorScreen>()
        ?.transport == ExternalDeviceTransport.INTERNET_ADB
    var suppressedOnMirror by remember { mutableStateOf(false) }

    LaunchedEffect(isOnInternetAdbMirror, internetAdbState) {
        when {
            internetAdbState !is InternetAdbState.Disconnected -> suppressedOnMirror = false
            isOnInternetAdbMirror -> suppressedOnMirror = true
            suppressedOnMirror -> {
                suppressedOnMirror = false
                internetAdbRepository.resetErrorState()
            }
        }
    }

    val disconnected = internetAdbState as? InternetAdbState.Disconnected
    if (disconnected != null && !isOnInternetAdbMirror && !suppressedOnMirror) {
        InternetAdbDisconnectedDialog(
            deviceName = disconnected.device?.deviceName,
            reason = disconnected.reason,
            onDismiss = { internetAdbRepository.resetErrorState() }
        )
    }
}

private inline fun <reified T : Any> NavGraphBuilder.animatedComposable(
    typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(),
    deepLinks: List<NavDeepLink> = emptyList(),
    noinline enterTransition: (
    AnimatedContentTransitionScope<NavBackStackEntry>.() -> @JvmSuppressWildcards EnterTransition?
    )? = null,
    noinline exitTransition: (
    AnimatedContentTransitionScope<NavBackStackEntry>.() -> @JvmSuppressWildcards ExitTransition?
    )? = null,
    noinline popEnterTransition: (
    AnimatedContentTransitionScope<NavBackStackEntry>.() -> @JvmSuppressWildcards EnterTransition?
    )? = enterTransition,
    noinline popExitTransition: (
    AnimatedContentTransitionScope<NavBackStackEntry>.() -> @JvmSuppressWildcards ExitTransition?
    )? = exitTransition,
    noinline sizeTransform: (
    AnimatedContentTransitionScope<NavBackStackEntry>.() -> @JvmSuppressWildcards SizeTransform?
    )? = null,
    noinline content: @Composable (AnimatedContentScope.(NavBackStackEntry) -> Unit)
) {
    composable<T>(
        typeMap = typeMap,
        deepLinks = deepLinks,
        enterTransition = enterTransition,
        exitTransition = exitTransition,
        popEnterTransition = popEnterTransition,
        popExitTransition = popExitTransition,
        sizeTransform = sizeTransform
    ) { backStackEntry ->
        val animatedContentScope = this
        CompositionLocalProvider(
            LocalAnimatedContentScope provides animatedContentScope
        ) {
            content(backStackEntry)
        }
    }
}

@Composable
private fun rememberSettingsGraph(
    prefs: State<Preferences>,
    settingsViewModel: SettingsViewModel
): SettingGraphState {
    return rememberSettingsGraphState {
        onBooleanChanged { key, newValue ->
            val sk = key as? SettingsKeys<*> ?: return@onBooleanChanged
            @Suppress("UNCHECKED_CAST")
            settingsViewModel.setBoolean(sk as SettingsKeys<Boolean>, newValue)
        }

        onIntChanged { key, newValue ->
            val sk = key as? SettingsKeys<*> ?: return@onIntChanged
            @Suppress("UNCHECKED_CAST")
            settingsViewModel.setInt(sk as SettingsKeys<Int>, newValue)
        }

        isChecked { key ->
            val sk = key as? SettingsKeys<*> ?: return@isChecked false
            if (sk.defaultValue !is Boolean) return@isChecked false
            prefs.value[booleanPreferencesKey(sk.name)] ?: (sk.defaultValue as Boolean)
        }

        selectedValue { key ->
            val sk = key as? SettingsKeys<*> ?: return@selectedValue -1
            if (sk.defaultValue !is Int) return@selectedValue -1
            prefs.value[intPreferencesKey(sk.name)] ?: (sk.defaultValue as Int)
        }
    }
}

private fun getNavRouteFromDeepLinkDestination(destination: DeeplinkDestination): NavRoutes {
    val navRoute = when (destination) {
        DeeplinkDestination.LOGCAT -> NavRoutes.LogcatScreen
        DeeplinkDestination.AI_CHAT -> NavRoutes.AiChatScreen
        DeeplinkDestination.PORTS -> NavRoutes.PortsScreen()
    }

    return navRoute
}

private fun navigateDeepLink(route: NavRoutes, navController: NavController) {
    navController.navigate(route) {
        launchSingleTop = true
    }
}
