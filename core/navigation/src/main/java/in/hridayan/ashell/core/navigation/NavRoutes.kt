package `in`.hridayan.ashell.core.navigation

import androidx.compose.runtime.Immutable
import `in`.hridayan.ashell.core.common.domain.model.AdbFileBrowserConnectionMode
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import kotlinx.serialization.Serializable

@Immutable
sealed class NavRoutes {
    @Serializable
    object AboutScreen : NavRoutes()

    @Serializable
    object AutoUpdateScreen : NavRoutes()

    @Serializable
    object BackupAndRestoreScreen : NavRoutes()

    @Serializable
    object BackupSchedulerScreen : NavRoutes()

    @Serializable
    object BehaviorScreen : NavRoutes()

    @Serializable
    object TranslatorsScreen : NavRoutes()

    @Serializable
    object ContributorsScreen : NavRoutes()

    @Serializable
    object ChangelogScreen : NavRoutes()

    @Serializable
    object SettingsSearchScreen : NavRoutes()

    @Serializable
    object LicensesScreen : NavRoutes()

    @Serializable
    object PrivacyPolicyScreen : NavRoutes()

    @Serializable
    object TermsOfServiceScreen : NavRoutes()

    @Serializable
    object LanguagesScreen : NavRoutes()

    @Serializable
    object CommandExamplesScreen : NavRoutes()

    @Serializable
    object CrashHistoryScreen : NavRoutes()

    @Serializable
    object CrashDetailsScreen : NavRoutes()

    @Serializable
    object DarkThemeScreen : NavRoutes()

    @Serializable
    object UiScaleScreen : NavRoutes()

    @Serializable
    object HomeScreen : NavRoutes()

    @Serializable
    object LocalAdbScreen : NavRoutes()

    @Serializable
    object LogsAndConfigurationScreen : NavRoutes()

    @Serializable
    object LookAndFeelScreen : NavRoutes()

    @Serializable
    object AiChatBubbleScreen : NavRoutes()

    @Serializable
    object MascotsScreen : NavRoutes()

    @Serializable
    object OnboardingScreen : NavRoutes()

    @Serializable
    object OtgAdbScreen : NavRoutes()

    @Serializable
    object PairingOtherDeviceScreen : NavRoutes()

    @Serializable
    object FastbootScreen : NavRoutes()

    @Serializable
    object AdbSideloadScreen : NavRoutes()

    /**
     * @property enableTcpIpAfterPairing set when the user arrives to open ADB's TCP port, so the port
     * is opened once pairing succeeds. Every other entry pairs and nothing more.
     */
    @Serializable
    data class PairingOwnDeviceScreen(
        val enableTcpIpAfterPairing: Boolean = false,
        val returnToHost: Boolean = false
    ) : NavRoutes()

    @Serializable
    object SettingsScreen : NavRoutes()

    @Serializable
    object GuidesScreen : NavRoutes()

    @Serializable
    data class WifiAdbScreen(val deviceName: String? = null) : NavRoutes()

    @Serializable
    data class FileBrowserScreen(
        val deviceAddress: String,
        val connectionMode: AdbFileBrowserConnectionMode = AdbFileBrowserConnectionMode.WIFI_ADB,
        val isOwnDevice: Boolean = false
    ) : NavRoutes()

    @Serializable
    data class MirrorScreen(val transport: ExternalDeviceTransport) : NavRoutes()

    @Serializable
    object TileDashboardScreen : NavRoutes()

    @Serializable
    data class CreateTileScreen(val tileId: Int) : NavRoutes()

    @Serializable
    object LogcatScreen : NavRoutes()

    /** Creates a logcat filter profile when [profileId] is null, otherwise edits that profile. */
    @Serializable
    data class LogcatFilterEditorScreen(val profileId: String? = null) : NavRoutes()

    @Serializable
    object AiModelsScreen : NavRoutes()

    @Serializable
    object PrivacySecurityScreen : NavRoutes()

    @Serializable
    object CloudModelsScreen : NavRoutes()

    @Serializable
    object GenerateColorSchemeScreen : NavRoutes()

    @Serializable
    data class EditColorSchemeScreen(val themeId: Int) : NavRoutes()

    @Serializable
    object AiChatScreen : NavRoutes()

    /** Lists tunnels, starting on the tunnels of [transport]'s device when it is set. */
    @Serializable
    data class PortsScreen(val transport: ExternalDeviceTransport? = null) : NavRoutes()

    /**
     * Creates a tunnel when [tunnelId] is null, otherwise edits that tunnel. A new tunnel reaches the
     * device on [transport] when it is set, and the network otherwise.
     */
    @Serializable
    data class TunnelEditorScreen(
        val tunnelId: String? = null,
        val transport: ExternalDeviceTransport? = null
    ) : NavRoutes()

    @Serializable
    object PortForwardSettingsScreen : NavRoutes()

    @Serializable
    data class InternetAdbSetupScreen(
        val inviteFragment: String? = null,
        val inviteEventId: Long = 0L,
        val initialTab: String? = null
    ) : NavRoutes()

    @Serializable
    object InternetAdbShellScreen : NavRoutes()
}


