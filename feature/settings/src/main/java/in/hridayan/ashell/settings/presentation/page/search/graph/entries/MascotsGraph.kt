package `in`.hridayan.ashell.settings.presentation.page.search.graph.entries

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.navigation.NavController
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.settings.presentation.page.search.graph.constants.SettingsGraphId
import `in`.hridayan.settingsgraph.search.SearchScreenScope

internal fun SearchScreenScope.mascotsGraph(navController: NavController) {
    screen(
        id = SettingsGraphId.MASCOTS,
        title = R.string.mascots,
        navigate = { navController.navigate(NavRoutes.MascotsScreen) { launchSingleTop = true } },
    ) {
        addMascotPlacementEntries()
        addMascotBehaviorEntries()
    }
}

private fun SearchScreenScope.addMascotPlacementEntries() {
    entry(key = SettingsKeys.MascotsEnabled) {
        title(R.string.mascot_show_app_wide)
        description(R.string.des_mascot_show_app_wide)
        icon(R.drawable.ic_smart_toy)
    }
    entry(key = SettingsKeys.MascotHeroEnabled) {
        title(R.string.mascot_hero_about)
        description(R.string.des_mascot_hero_about)
        icon(Icons.Rounded.Info)
    }
    entry(key = SettingsKeys.MascotShellEnabled) {
        title(R.string.mascot_shell_screens)
        description(R.string.des_mascot_shell_screens)
        icon(Icons.Rounded.Terminal)
    }
    entry(key = SettingsKeys.MascotAiEnabled) {
        title(R.string.mascot_ai_chat)
        description(R.string.des_mascot_ai_chat)
        icon(Icons.Rounded.AutoAwesome)
    }
}

private fun SearchScreenScope.addMascotBehaviorEntries() {
    entry(key = SettingsKeys.MascotInteractionsEnabled) {
        title(R.string.mascot_touch_interactions)
        description(R.string.des_mascot_touch_interactions)
        icon(Icons.Rounded.TouchApp)
    }
    entry(key = SettingsKeys.MascotIdleAnimationsEnabled) {
        title(R.string.mascot_idle_animations)
        description(R.string.des_mascot_idle_animations)
        icon(R.drawable.ic_smart_toy)
    }
    entry(key = SettingsKeys.MascotMotionMode) {
        title(R.string.mascot_motion_mode)
        keywords(
            R.string.mascot_motion_follow_system,
            R.string.mascot_motion_always_on,
            R.string.mascot_motion_still,
        )
    }
}
