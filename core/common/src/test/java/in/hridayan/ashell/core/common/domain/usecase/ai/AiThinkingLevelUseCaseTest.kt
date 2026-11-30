package `in`.hridayan.ashell.core.common.domain.usecase.ai

import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AiThinkingLevelUseCaseTest {

    @Test
    fun `defaults to auto when nothing has been saved`() = runTest {
        val settings = FakeSettingsRepository()

        val level = GetAiThinkingLevelUseCase(settings).invoke()

        assertEquals(ThinkingLevel.AUTO, level)
    }

    @Test
    fun `falls back to auto when stored id is unknown`() = runTest {
        val settings = FakeSettingsRepository(
            mapOf(SettingsKeys.AiThinkingLevel.name to "invalid_tier")
        )

        val level = GetAiThinkingLevelUseCase(settings).invoke()

        assertEquals(ThinkingLevel.AUTO, level)
    }

    @Test
    fun `persists and emits updated thinking level`() = runTest {
        val settings = FakeSettingsRepository()
        val get = GetAiThinkingLevelUseCase(settings)
        val set = SetAiThinkingLevelUseCase(settings)

        set(ThinkingLevel.HIGH)

        assertEquals(ThinkingLevel.HIGH, get())
        assertEquals(ThinkingLevel.HIGH, get.asFlow().first())
        assertEquals(ThinkingLevel.HIGH.id, settings.peekString(SettingsKeys.AiThinkingLevel))
    }
}
