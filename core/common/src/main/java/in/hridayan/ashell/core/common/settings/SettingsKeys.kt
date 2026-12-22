package `in`.hridayan.ashell.core.common.settings

import android.os.Environment
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Stable
import `in`.hridayan.ashell.core.common.domain.model.AiChatBubbleStyle
import `in`.hridayan.ashell.core.common.domain.model.LogcatBufferSize
import `in`.hridayan.ashell.core.common.domain.model.LogcatWorkingMode
import `in`.hridayan.ashell.core.common.domain.model.PortForwardDefaults
import `in`.hridayan.ashell.core.common.domain.model.SortType
import `in`.hridayan.ashell.core.common.domain.provider.SeedColorProvider
import `in`.hridayan.settingsgraph.model.SettingsKey
import kotlin.reflect.KClass

/**
 * All settings keys used by the app.
 *
 * Each entry is a typed singleton carrying its own [defaultValue].
 * The [name] property is used as the DataStore preferences key.
 *
 * **Adding a new key**: just add a `data object` here â€” [entries] and the
 * typed sub-lists are auto-discovered via sealed-class reflection.
 */
@Stable
sealed class SettingsKeys<out T>(
    override val name: String,
    override val defaultValue: T,
) : SettingsKey<T> {

    /** Backward-compatible alias for [defaultValue]. */
    val default: T get() = defaultValue

    // Action only keys

    data object About : SettingsKeys<Nothing?>("ABOUT", null)
    data object AiCacheClear : SettingsKeys<Nothing?>("AI_CACHE_CLEAR", null)
    data object AiChatBubble : SettingsKeys<Nothing?>("AI_CHAT_BUBBLE", null)
    data object AiModels : SettingsKeys<Nothing?>("AI_MODELS", null)
    data object AppPermissions : SettingsKeys<Nothing?>("APP_PERMISSIONS", null)
    data object AutoBackupFolder : SettingsKeys<Nothing?>("AUTO_BACKUP_FOLDER", null)
    data object AutoBackupTime : SettingsKeys<Nothing?>("AUTO_BACKUP_TIME", null)
    data object BackupAndRestore : SettingsKeys<Nothing?>("BACKUP_AND_RESTORE", null)
    data object BackupAppData : SettingsKeys<Nothing?>("BACKUP_APP_DATA", null)
    data object BackupAppDatabase : SettingsKeys<Nothing?>("BACKUP_APP_DATABASE", null)
    data object BackupAppSettings : SettingsKeys<Nothing?>("BACKUP_APP_SETTINGS", null)
    data object BackupScheduler : SettingsKeys<Nothing?>("BACKUP_SCHEDULER", null)
    data object Behavior : SettingsKeys<Nothing?>("BEHAVIOR", null)
    data object Changelogs : SettingsKeys<Nothing?>("CHANGELOGS", null)
    data object CloudModels : SettingsKeys<Nothing?>("CLOUD_MODELS", null)
    data object Contributors : SettingsKeys<Nothing?>("CONTRIBUTORS", null)
    data object CrashHistory : SettingsKeys<Nothing?>("CRASH_HISTORY", null)
    data object CustomUiScale : SettingsKeys<Nothing?>("CUSTOM_UI_SCALE", null)
    data object DarkTheme : SettingsKeys<Nothing?>("DARK_THEME", null)
    data object ExportConfiguration : SettingsKeys<Nothing?>("EXPORT_CONFIGURATION", null)
    data object FeatureRequest : SettingsKeys<Nothing?>("FEATURE_REQUEST", null)
    data object Language : SettingsKeys<Nothing?>("LANGUAGE", null)
    data object Licenses : SettingsKeys<Nothing?>("LICENSES", null)
    data object LogsAndConfiguration : SettingsKeys<Nothing?>("LOGS_AND_CONFIGURATION", null)
    data object LookAndFeel : SettingsKeys<Nothing?>("LOOK_AND_FEEL", null)
    data object Mascots : SettingsKeys<Nothing?>("MASCOTS", null)
    data object PortForwarding : SettingsKeys<Nothing?>("PORT_FORWARDING", null)
    data object PortForwardClearRecentHosts :
        SettingsKeys<Nothing?>("PORT_FORWARD_CLEAR_RECENT_HOSTS", null)

    data object PortForwardLocalNetworkAccess :
        SettingsKeys<Nothing?>("PORT_FORWARD_LOCAL_NETWORK_ACCESS", null)

    data object PortForwardNotificationSettings :
        SettingsKeys<Nothing?>("PORT_FORWARD_NOTIFICATION_SETTINGS", null)

    data object PrivacyAndSecurity : SettingsKeys<Nothing?>("PRIVACY_AND_SECURITY", null)
    data object PrivacyPolicy : SettingsKeys<Nothing?>("PRIVACY_POLICY", null)
    data object TermsOfService : SettingsKeys<Nothing?>("TERMS_OF_SERVICE", null)
    data object QuickSettingsTiles : SettingsKeys<Nothing?>("QUICK_SETTINGS_TILES", null)
    data object Report : SettingsKeys<Nothing?>("REPORT", null)
    data object ResetAppSettings : SettingsKeys<Nothing?>("RESET_APP_SETTINGS", null)
    data object RestoreAppData : SettingsKeys<Nothing?>("RESTORE_APP_DATA", null)
    data object Translators : SettingsKeys<Nothing?>("TRANSLATORS", null)

    // Boolean Keys

    data object AiCacheAutoClear : SettingsKeys<Boolean>("AI_CACHE_AUTO_CLEAR", false)
    data object AiCacheEnabled : SettingsKeys<Boolean>("AI_CACHE_ENABLED", true)
    data object AiChatBubbleEnabled : SettingsKeys<Boolean>("AI_CHAT_BUBBLE_ENABLED", true)
    data object AiSkillCommandExecution : SettingsKeys<Boolean>("AI_SKILL_COMMAND_EXECUTION", false)
    data object AiSkillDatabase : SettingsKeys<Boolean>("AI_SKILL_DATABASE", true)
    data object AiSkillDeviceDiagnostics :
        SettingsKeys<Boolean>("AI_SKILL_DEVICE_DIAGNOSTICS", true)

    data object AiSkillPackages : SettingsKeys<Boolean>("AI_SKILL_PACKAGES", false)
    data object AiSkillQuickSettings : SettingsKeys<Boolean>("AI_SKILL_QUICK_SETTINGS", true)
    data object AutoBackupCloudEnabled : SettingsKeys<Boolean>("AUTO_BACKUP_CLOUD_ENABLED", true)
    data object AutoBackupDeleteExisting :
        SettingsKeys<Boolean>("AUTO_BACKUP_DELETE_EXISTING", true)

    data object AutoBackupEnabled : SettingsKeys<Boolean>("AUTO_BACKUP_ENABLED", false)
    data object AutoBackupLocalEnabled : SettingsKeys<Boolean>("AUTO_BACKUP_LOCAL_ENABLED", true)
    data object AutoDarkModeOnBatterySaver :
        SettingsKeys<Boolean>("AutoDarkModeOnBatterySaver", false)

    data object AutoScaleUi : SettingsKeys<Boolean>("AUTO_SCALE_UI", false)
    data object AutoUpdate : SettingsKeys<Boolean>("AUTO_UPDATE", false)
    data object ClearOutputConfirmation : SettingsKeys<Boolean>("CLEAR_OUTPUT_CONFIRMATION", true)
    data object DefaultLaunchIsLocalAdb :
        SettingsKeys<Boolean>("DEFAULT_LAUNCH_IS_LOCAL_ADB", false)

    data object DeviceDockExpanded : SettingsKeys<Boolean>("DEVICE_DOCK_EXPANDED", false)
    data object DisableSoftKeyboard : SettingsKeys<Boolean>("DISABLE_SOFT_KEYBOARD", false)
    data object DynamicColors : SettingsKeys<Boolean>("DYNAMIC_COLORS", true)
    data object EnableDirectDownload : SettingsKeys<Boolean>("ENABLE_DIRECT_DOWNLOAD", true)
    data object FirstLaunch : SettingsKeys<Boolean>("FIRST_LAUNCH", true)
    data object HapticsAndVibration : SettingsKeys<Boolean>("HAPTICS_AND_VIBRATION", true)
    data object HideAndroid17AdbNotice : SettingsKeys<Boolean>("HIDE_ANDROID_17_ADB_NOTICE", false)
    data object HighContrastDarkMode : SettingsKeys<Boolean>("HIGH_CONTRAST_DARK_MODE", false)
    data object IsCustomColorSchemeDarkThemed :
        SettingsKeys<Boolean>("IS_CUSTOM_COLOR_SCHEME_DARK_THEMED", false)

    data object KeepShizukuHelperAlive : SettingsKeys<Boolean>("KEEP_SHIZUKU_HELPER_ALIVE", false)
    data object MascotAiEnabled : SettingsKeys<Boolean>("MASCOT_AI_ENABLED", true)
    data object MascotHeroEnabled : SettingsKeys<Boolean>("MASCOT_HERO_ENABLED", true)
    data object MascotIdleAnimationsEnabled : SettingsKeys<Boolean>("MASCOT_IDLE_ANIMATIONS_ENABLED", true)
    data object MascotInteractionsEnabled : SettingsKeys<Boolean>("MASCOT_INTERACTIONS_ENABLED", true)
    data object MascotsEnabled : SettingsKeys<Boolean>("MASCOTS_ENABLED", true)
    data object MascotShellEnabled : SettingsKeys<Boolean>("MASCOT_SHELL_ENABLED", true)
    data object MirrorAudioUsb : SettingsKeys<Boolean>("MIRROR_AUDIO_USB", false)
    data object MirrorAudioWifi : SettingsKeys<Boolean>("MIRROR_AUDIO_WIFI", false)
    data object MirrorFullscreenHintShown : SettingsKeys<Boolean>("MIRROR_FULLSCREEN_HINT_SHOWN", false)
    data object MirrorStatsOverlay : SettingsKeys<Boolean>("MIRROR_STATS_OVERLAY", false)
    data object NewCommandsAvailable : SettingsKeys<Boolean>("NEW_COMMANDS_AVAILABLE", true)
    data object PortForwardAllowLanSharing : SettingsKeys<Boolean>("PORT_FORWARD_ALLOW_LAN_SHARING", false)
    data object PortForwardAutoStart : SettingsKeys<Boolean>("PORT_FORWARD_AUTO_START", true)
    data object PortForwardResumeOnReconnect :
        SettingsKeys<Boolean>("PORT_FORWARD_RESUME_ON_RECONNECT", true)

    data object PortForwardStopOnTaskRemoved :
        SettingsKeys<Boolean>("PORT_FORWARD_STOP_ON_TASK_REMOVED", false)

    data object PortForwardUnexpectedStopAlerts :
        SettingsKeys<Boolean>("PORT_FORWARD_UNEXPECTED_STOP_ALERTS", true)

    data object RequireAuthentication : SettingsKeys<Boolean>("REQUIRE_AUTHENTICATION", false)
    data object RequireAuthenticationForBackups :
        SettingsKeys<Boolean>("REQUIRE_AUTHENTICATION_FOR_BACKUPS", false)

    data object SaveWholeOutput : SettingsKeys<Boolean>("SAVE_WHOLE_OUTPUT", true)
    data object ScrollBottomHaptic : SettingsKeys<Boolean>("SCROLL_BOTTOM_HAPTIC", true)
    data object SmoothScrolling : SettingsKeys<Boolean>("SMOOTH_SCROLLING", true)
    data object UseBiometrics : SettingsKeys<Boolean>("USE_BIOMETRICS", false)
    data object UserGeneratedColorSchemeApplied :
        SettingsKeys<Boolean>("USER_GENERATED_COLOR_SCHEME_APPLIED", false)

    // Float keys

    data object FontSizeMultiplier : SettingsKeys<Float>("FONT_SIZE_MULTIPLIER", 1f)
    data object ScreenDensityMultiplier : SettingsKeys<Float>("SCREEN_DENSITY_MULTIPLIER", 1f)

    // Int Keys

    data object AiCacheDays : SettingsKeys<Int>("AI_CACHE_DAYS", 30)
    data object AppliedCustomThemeId : SettingsKeys<Int>("APPLIED_CUSTOM_THEME_ID", 0)
    data object AuthenticationTimeout : SettingsKeys<Int>("AUTHENTICATION_TIMEOUT", 0)
    data object AutoBackupFrequency : SettingsKeys<Int>("AUTO_BACKUP_FREQUENCY", 0)
    data object AutoBackupTimeHour : SettingsKeys<Int>("AUTO_BACKUP_TIME_HOUR", 2)
    data object AutoBackupTimeMinute : SettingsKeys<Int>("AUTO_BACKUP_TIME_MINUTE", 0)
    data object AutoBackupType : SettingsKeys<Int>("AUTO_BACKUP_TYPE", 2)
    data object BookmarkSortType : SettingsKeys<Int>("BOOKMARK_SORT_TYPE", SortType.AZ)
    data object CommandSortType : SettingsKeys<Int>("COMMAND_SORT_TYPE", SortType.AZ)
    data object FontFamily : SettingsKeys<Int>("FONT_FAMILY", 0)
    data object GithubReleaseType : SettingsKeys<Int>("GITHUB_RELEASE_TYPE", 1)
    data object LocalAdbWorkingMode :
        SettingsKeys<Int>(
            "LOCAL_ADB_WORKING_MODE",
            `in`.hridayan.ashell.core.common.domain.model.localadb.LocalAdbWorkingMode.BASIC
        )

    data object LogcatBufferLimit :
        SettingsKeys<Int>("LOGCAT_BUFFER_LIMIT_MB", LogcatBufferSize.DEFAULT)

    data object LogcatMode :
        SettingsKeys<Int>("LOGCAT_WORKING_MODE", LogcatWorkingMode.DEFAULT)

    data object MascotMotionMode :
        SettingsKeys<Int>(
            "MASCOT_MOTION_MODE",
            `in`.hridayan.ashell.core.common.domain.model.MascotMotionMode.FOLLOW_SYSTEM
        )

    data object MirrorBitrateUsb : SettingsKeys<Int>("MIRROR_BITRATE_USB", 0)
    data object MirrorBitrateWifi : SettingsKeys<Int>("MIRROR_BITRATE_WIFI", 0)
    data object MirrorFrameRateUsb : SettingsKeys<Int>("MIRROR_FRAME_RATE_USB", 0)
    data object MirrorFrameRateWifi : SettingsKeys<Int>("MIRROR_FRAME_RATE_WIFI", 0)
    data object MirrorResolutionUsb : SettingsKeys<Int>("MIRROR_RESOLUTION_USB", -1)
    data object MirrorResolutionWifi : SettingsKeys<Int>("MIRROR_RESOLUTION_WIFI", -1)

    data object PortForwardConnectTimeoutSeconds :
        SettingsKeys<Int>("PORT_FORWARD_CONNECT_TIMEOUT_SECONDS", PortForwardDefaults.CONNECT_TIMEOUT_SECONDS)

    data object PortForwardMaxConnections :
        SettingsKeys<Int>("PORT_FORWARD_MAX_CONNECTIONS", PortForwardDefaults.MAX_CONNECTIONS)

    data object PortForwardWaitTimeoutMinutes :
        SettingsKeys<Int>("PORT_FORWARD_WAIT_TIMEOUT_MINUTES", PortForwardDefaults.WAIT_TIMEOUT_MINUTES)

    data object PaletteStyle : SettingsKeys<Int>(
        "PALETTE_STYLE",
        `in`.hridayan.ashell.core.common.domain.model.PaletteStyle.TONAL_SPOT.ordinal
    )

    data object PrimarySeed : SettingsKeys<Int>("PRIMARY_SEED", SeedColorProvider.primary)
    data object SavedLegalDocsVersion : SettingsKeys<Int>("SAVED_LEGAL_DOCS_VERSION", 0)
    data object SavedVersionCode : SettingsKeys<Int>("SAVED_VERSION_CODE", 0)
    data object TerminalFontStyle :
        SettingsKeys<Int>(
            "TERMINAL_FONT_STYLE",
            `in`.hridayan.ashell.core.common.domain.model.TerminalFontStyle.MONOSPACE
        )

    data object ThemeMode :
        SettingsKeys<Int>("THEME_MODE", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    // String Keys

    data object LastLocalBackupTime : SettingsKeys<String>("LAST_LOCAL_BACKUP_TIME", "")
    data object OutputSaveDirectory : SettingsKeys<String>(
        "OUTPUT_SAVE_DIRECTORY",
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    )

    data object LastSavedFileUri : SettingsKeys<String>("LAST_SAVED_FILE_URI", "")
    data object MirrorCodecUsb : SettingsKeys<String>("MIRROR_CODEC_USB", "h264")
    data object MirrorCodecWifi : SettingsKeys<String>("MIRROR_CODEC_WIFI", "h264")
    data object MirrorQualityUsb : SettingsKeys<String>("MIRROR_QUALITY_USB", "auto")
    data object MirrorQualityWifi : SettingsKeys<String>("MIRROR_QUALITY_WIFI", "auto")
    data object GoogleAccountEmail : SettingsKeys<String>("GOOGLE_ACCOUNT_EMAIL", "")
    data object GoogleAccountPhotoUrl : SettingsKeys<String>("GOOGLE_ACCOUNT_PHOTO_URL", "")
    data object LastCloudBackupTime : SettingsKeys<String>("LAST_CLOUD_BACKUP_TIME", "")
    data object LastCloudBackupType : SettingsKeys<String>("LAST_CLOUD_BACKUP_TYPE", "None")
    data object LastLocalBackupType : SettingsKeys<String>("LAST_LOCAL_BACKUP_TYPE", "None")
    data object RecentSearchKeys : SettingsKeys<String>("RECENT_SEARCH_KEYS", "")
    data object AutoBackupFolderUri : SettingsKeys<String>("AUTO_BACKUP_FOLDER_URI", "")
    data object AutoBackupFolderName : SettingsKeys<String>("AUTO_BACKUP_FOLDER_NAME", "")
    data object LastAutoBackupLocalSuccessTime :
        SettingsKeys<String>("LAST_AUTO_BACKUP_LOCAL_SUCCESS_TIME", "")

    data object LastAutoBackupLocalError : SettingsKeys<String>("LAST_AUTO_BACKUP_LOCAL_ERROR", "")
    data object LastAutoBackupCloudSuccessTime :
        SettingsKeys<String>("LAST_AUTO_BACKUP_CLOUD_SUCCESS_TIME", "")

    data object LastAutoBackupCloudError : SettingsKeys<String>("LAST_AUTO_BACKUP_CLOUD_ERROR", "")

    data object AiChatBubbleStyleKey : SettingsKeys<String>("AI_CHAT_BUBBLE_STYLE", AiChatBubbleStyle.DEFAULT.id)
    data object AiCloudProvider : SettingsKeys<String>("AI_CLOUD_PROVIDER", "")
    data object AiThinkingLevel : SettingsKeys<String>("AI_THINKING_LEVEL", "auto")

    data object InternetAdbAutoReconnect : SettingsKeys<Boolean>("INTERNET_ADB_AUTO_RECONNECT", true)
    data object InternetAdbHostTcpIpOptIn : SettingsKeys<Boolean>("INTERNET_ADB_HOST_TCPIP_OPT_IN", false)
    data object InternetAdbPreferDirectP2p : SettingsKeys<Boolean>("INTERNET_ADB_PREFER_DIRECT_P2P", true)
    data object MirrorAudioInternet : SettingsKeys<Boolean>("MIRROR_AUDIO_INTERNET", false)

    data object MirrorResolutionInternet : SettingsKeys<Int>("MIRROR_RESOLUTION_INTERNET", -1)
    data object MirrorFrameRateInternet : SettingsKeys<Int>("MIRROR_FRAME_RATE_INTERNET", 0)
    data object MirrorBitrateInternet : SettingsKeys<Int>("MIRROR_BITRATE_INTERNET", 0)

    data object MirrorCodecInternet : SettingsKeys<String>("MIRROR_CODEC_INTERNET", "h264")
    data object MirrorQualityInternet : SettingsKeys<String>("MIRROR_QUALITY_INTERNET", "auto")
    data object InternetAdbRelayUrl : SettingsKeys<String>("INTERNET_ADB_RELAY_URL", "wss://relay.ashellyou.com/ws")
    data object InternetAdbCustomRelayHistory : SettingsKeys<String>("INTERNET_ADB_CUSTOM_RELAY_HISTORY", "")
    data object InternetAdbTurnUrl : SettingsKeys<String>("INTERNET_ADB_TURN_URL", "")
    data object InternetAdbTurnUsername : SettingsKeys<String>("INTERNET_ADB_TURN_USERNAME", "")
    data object InternetAdbTurnPassword : SettingsKeys<String>("INTERNET_ADB_TURN_PASSWORD", "")


    companion object {
        /**
         * All key instances â€” auto-discovered from sealed subclasses.
         * Adding a new `data object` is all you need to do.
         */
        @Suppress("UNCHECKED_CAST")
        val entries: List<SettingsKeys<*>> by lazy {
            SettingsKeys::class.sealedSubclasses
                .mapNotNull { (it as KClass<SettingsKeys<*>>).objectInstance }
        }

        /** Boolean keys only â€” auto-derived from [entries]. */
        @Suppress("UNCHECKED_CAST")
        val booleanEntries: List<SettingsKeys<Boolean>> by lazy {
            entries.filter { it.default is Boolean } as List<SettingsKeys<Boolean>>
        }

        /** Int keys only â€” auto-derived from [entries]. */
        @Suppress("UNCHECKED_CAST")
        val intEntries: List<SettingsKeys<Int>> by lazy {
            entries.filter { it.default is Int } as List<SettingsKeys<Int>>
        }

        /** String keys only â€” auto-derived from [entries]. */
        @Suppress("UNCHECKED_CAST")
        val stringEntries: List<SettingsKeys<String>> by lazy {
            entries.filter { it.default is String } as List<SettingsKeys<String>>
        }

        /** Replaces enum `valueOf()`. Throws [NoSuchElementException] if not found. */
        fun valueOf(name: String): SettingsKeys<*> =
            entries.first { it.name == name }

        /** Safe version of [valueOf] â€” returns null if not found. */
        fun valueOfOrNull(name: String): SettingsKeys<*>? =
            entries.firstOrNull { it.name == name }
    }
}

