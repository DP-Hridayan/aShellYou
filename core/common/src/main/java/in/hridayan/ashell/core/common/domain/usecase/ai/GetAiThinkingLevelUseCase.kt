package `in`.hridayan.ashell.core.common.domain.usecase.ai

import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves the user's selected reasoning depth for AI chat.
 */
@Singleton
class GetAiThinkingLevelUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
) {
    fun asFlow(): Flow<ThinkingLevel> =
        settingsRepository.getString(SettingsKeys.AiThinkingLevel).map(ThinkingLevel::fromId)

    suspend operator fun invoke(): ThinkingLevel =
        ThinkingLevel.fromId(settingsRepository.getString(SettingsKeys.AiThinkingLevel).first())
}
