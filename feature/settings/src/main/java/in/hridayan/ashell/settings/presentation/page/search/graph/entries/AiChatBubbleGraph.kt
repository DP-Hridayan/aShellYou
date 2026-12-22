package `in`.hridayan.ashell.settings.presentation.page.search.graph.entries

import androidx.navigation.NavController
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.settings.presentation.page.search.graph.constants.SettingsGraphId
import `in`.hridayan.settingsgraph.search.SearchScreenScope

internal fun SearchScreenScope.aiChatBubbleGraph(
    navController: NavController,
    aiEnabled: Boolean,
) {
    screen(
        id = SettingsGraphId.AI_CHAT_BUBBLE,
        title = R.string.ai_chat_bubble,
        navigate = {
            navController.navigate(NavRoutes.AiChatBubbleScreen) {
                launchSingleTop = true
            }
        },
    ) {
        availableWhen(aiEnabled)
        addAiChatBubbleEntries()
    }
}

private fun SearchScreenScope.addAiChatBubbleEntries() {
    entry(key = SettingsKeys.AiChatBubbleEnabled) {
        title(R.string.ai_chat_bubble_show)
        description(R.string.des_ai_chat_bubble_show)
        icon(R.drawable.ic_chat_bubble)
        keywords(
            R.string.adb_agent,
            R.string.ai_chat_bubble_ask_agent,
        )
    }
    entry(key = SettingsKeys.AiChatBubbleStyleKey) {
        title(R.string.ai_chat_bubble_style)
        keywords(
            R.string.adb_agent,
            R.string.ai_chat_bubble_ask_agent,
            R.string.cd_ai_bubble_style_terminal,
            R.string.cd_ai_bubble_style_cookie,
            R.string.cd_ai_bubble_style_agent,
            R.string.cd_ai_bubble_style_layered,
            R.string.cd_ai_bubble_style_extended,
        )
    }
}
