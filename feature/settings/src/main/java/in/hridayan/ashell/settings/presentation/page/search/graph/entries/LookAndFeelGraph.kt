package `in`.hridayan.ashell.settings.presentation.page.search.graph.entries

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.navigation.NavController
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.settings.presentation.page.search.graph.constants.SettingsGraphId
import `in`.hridayan.settingsgraph.search.SearchScreenScope

internal fun SearchScreenScope.lookAndFeelGraph(
    navController: NavController,
    aiEnabled: Boolean,
    supportsDynamicColor: Boolean,
    dynamicColorEnabled: Boolean,
    customSchemeApplied: Boolean,
    hapticsEnabled: Boolean,
) {
    screen(
        id = SettingsGraphId.LOOK_AND_FEEL,
        title = R.string.look_and_feel,
        navigate = {
            navController.navigate(NavRoutes.LookAndFeelScreen) {
                launchSingleTop = true
            }
        },
    ) {
        addThemeEntries(supportsDynamicColor, dynamicColorEnabled, customSchemeApplied)
        addDisplayAndPersonalizationEntries(aiEnabled)
        addAdditionalLookAndFeelEntries(hapticsEnabled)
        darkThemeGraph(navController)
        mascotsGraph(navController)
        aiChatBubbleGraph(navController, aiEnabled = aiEnabled)
    }
}

private fun SearchScreenScope.addThemeEntries(
    supportsDynamicColor: Boolean,
    dynamicColorEnabled: Boolean,
    customSchemeApplied: Boolean,
) {
    entry(key = SettingsKeys.DynamicColors) {
        title(R.string.dynamic_colors)
        description(R.string.des_dynamic_colors)
        icon(R.drawable.ic_dynamic_color)
        availableWhen(supportsDynamicColor)
    }
    entry(key = SettingsKeys.PaletteStyle) {
        title(R.string.palette_style)
        description(R.string.des_palette_style)
        icon(R.drawable.ic_styles)
        availableWhen(!(dynamicColorEnabled || customSchemeApplied))
    }
    entry(key = SettingsKeys.DarkTheme) {
        title(R.string.dark_theme)
        description(R.string.des_dark_theme)
        icon(Icons.Outlined.DarkMode)
        availableWhen(!customSchemeApplied || dynamicColorEnabled)
    }
}

private fun SearchScreenScope.addDisplayAndPersonalizationEntries(aiEnabled: Boolean) {
    entry(key = SettingsKeys.FontFamily) {
        title(R.string.font_family)
        description(R.string.des_font_family)
        icon(Icons.Rounded.TextFields)
    }
    entry(key = SettingsKeys.AutoScaleUi) {
        title(R.string.auto_scale_ui)
        description(R.string.des_auto_scale_ui)
        icon(R.drawable.ic_transform)
    }
    entry(key = SettingsKeys.CustomUiScale) {
        title(R.string.custom_ui_scale)
        description(R.string.des_ui_scale)
        icon(R.drawable.ic_high_density)
    }
    entry(key = SettingsKeys.Mascots) {
        title(R.string.mascots)
        description(R.string.des_mascots)
        icon(R.drawable.ic_smart_toy)
    }
    entry(key = SettingsKeys.AiChatBubble) {
        title(R.string.ai_chat_bubble)
        description(R.string.des_ai_chat_bubble)
        icon(R.drawable.ic_chat_bubble)
        availableWhen(aiEnabled)
        keywords(R.string.adb_agent, R.string.ai_chat_bubble_ask_agent)
    }
}

private fun SearchScreenScope.addAdditionalLookAndFeelEntries(hapticsEnabled: Boolean) {
    entry(key = SettingsKeys.HapticsAndVibration) {
        title(R.string.haptics_and_vibration)
        description(R.string.des_haptics_and_vibration)
        icon(R.drawable.ic_vibration)
    }
    entry(key = SettingsKeys.ScrollBottomHaptic) {
        title(R.string.scroll_bottom_vibration)
        description(R.string.des_scroll_bottom_vibration)
        icon(Icons.Rounded.VerticalAlignBottom)
        availableWhen(hapticsEnabled)
    }
    entry(key = SettingsKeys.Language) {
        title(R.string.default_language)
        description(R.string.des_default_language)
        icon(R.drawable.ic_language)
    }
}
