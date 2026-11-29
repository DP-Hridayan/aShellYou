package `in`.hridayan.ashell.core.common.domain.usecase.ai

import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the user's chosen reasoning depth for AI chat.
 */
@Singleton
class SetAiThinkingLevelUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(level: ThinkingLevel) {
        settingsRepository.setString(SettingsKeys.AiThinkingLevel, level.id)
    }
}
