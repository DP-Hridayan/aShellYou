package `in`.hridayan.ashell.ai.presentation.components.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.InteractiveAdbMascot
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotController
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotConfig
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.rememberMascotReducedMotion
import `in`.hridayan.ashell.core.resources.R

@Composable
fun NewChatWelcomeUI(
    modifier: Modifier = Modifier
) {
    val hapticsEnabled = LocalSettings.current[SettingsKeys.HapticsAndVibration]
    val mascotConfig = rememberMascotConfig()
    val mascotReducedMotion = rememberMascotReducedMotion(mascotConfig)
    val mascotController = remember(mascotReducedMotion, mascotConfig.idleAnimationsEnabled) {
        val pool = if (mascotConfig.idleAnimationsEnabled) AdbMascotClip.defaultIdlePool else emptyList()
        AdbMascotController(idlePool = pool, reducedMotion = mascotReducedMotion)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (mascotConfig.enabled && mascotConfig.aiEnabled) {
            InteractiveAdbMascot(
                modifier = Modifier.size(164.dp),
                controller = mascotController,
                enableHaptics = hapticsEnabled,
                enableInteractions = mascotConfig.interactionsEnabled,
            )

            Spacer(modifier = Modifier.height(24.dp))
        }

        Text(
            text = stringResource(R.string.ai_new_chat_welcome_msg),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}
