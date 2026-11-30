package `in`.hridayan.ashell.ai.data.remote

import `in`.hridayan.ashell.ai.data.remote.dto.GeminiContent
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiFunctionCall
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiFunctionDeclaration
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiFunctionResponse
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiGenerationConfig
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiPart
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiRequest
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiSchema
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiSchemaProperty
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiThinkingConfig
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiTool
import `in`.hridayan.ashell.core.common.domain.model.ai.AiTool
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject

private const val ROLE_USER = "user"
private const val RESULT_KEY = "result"
private const val DEFAULT_TEMPERATURE = 0.0f
private const val DEFAULT_MAX_TOKENS = 8192
private const val GEMINI_4_PREFIX = "gemini-4-"
private const val LEVEL_MINIMAL = "MINIMAL"
private const val LEVEL_LOW = "LOW"
private const val LEVEL_MEDIUM = "MEDIUM"
private const val LEVEL_HIGH = "HIGH"

internal object GeminiRequestMapper {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun mapTools(tools: List<AiTool>): List<GeminiTool> {
        return tools.map { tool ->
            GeminiTool(
                functionDeclarations = listOf(
                    GeminiFunctionDeclaration(
                        name = tool.name,
                        description = tool.description,
                        parameters = tool.parametersSchema?.let { schema ->
                            GeminiSchema(
                                type = schema.type,
                                properties = schema.properties.mapValues {
                                    GeminiSchemaProperty(
                                        type = it.value.type,
                                        description = it.value.description
                                    )
                                },
                                required = schema.required.takeIf { it.isNotEmpty() }
                            )
                        }
                    )
                )
            )
        }
    }

    fun mapHistory(history: List<LlmMessage>): MutableList<GeminiContent> =
        history.mapNotNull { message ->
            if (message.toolResponses.isNotEmpty()) {
                toolResponseContent(message)
            } else {
                decodeOwnPayload(message) ?: fallbackContent(message)
            }
        }.toMutableList()

    fun createRequest(
        systemPrompt: String,
        contents: List<GeminiContent>,
        geminiTools: List<GeminiTool>?,
        maxOutputTokens: Int = DEFAULT_MAX_TOKENS,
        model: String = "",
        thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
        includeThoughts: Boolean = false,
    ): GeminiRequest {
        return GeminiRequest(
            systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = systemPrompt))),
            contents = contents,
            generationConfig = GeminiGenerationConfig(
                temperature = if (model.startsWith(GEMINI_4_PREFIX)) null else DEFAULT_TEMPERATURE,
                maxOutputTokens = maxOutputTokens,
                thinkingConfig = thinkingConfigFor(model, thinkingLevel, includeThoughts),
            ),
            tools = geminiTools?.takeIf { it.isNotEmpty() }
        )
    }

    fun isThought(part: GeminiPart): Boolean =
        (part.thought as? JsonPrimitive)?.booleanOrNull == true

    fun answerText(content: GeminiContent): String =
        content.parts.filterNot(::isThought).mapNotNull { it.text }.joinToString("")

    fun thoughtText(content: GeminiContent): String? =
        content.parts.filter(::isThought).mapNotNull { it.text }.joinToString("")
            .takeIf { it.isNotBlank() }

    fun encodeContent(content: GeminiContent): String =
        json.encodeToString(GeminiContent.serializer(), content)

    fun toolResponseContent(message: LlmMessage): GeminiContent = GeminiContent(
        role = ROLE_USER,
        parts = message.toolResponses.map { response ->
            GeminiPart(
                functionResponse = GeminiFunctionResponse(
                    name = response.name,
                    response = buildJsonObject { put(RESULT_KEY, JsonPrimitive(response.result)) }
                )
            )
        }
    )
}

private fun supportsMinimalThinking(model: String): Boolean =
    model == "gemini-flash-lite-latest" || model.startsWith("gemini-3.5-flash-lite")

private fun supportsFlashThinking(model: String): Boolean =
    model == "gemini-flash-latest" ||
        model.startsWith(GEMINI_4_PREFIX) ||
        model.startsWith("gemini-3.8-flash")

private fun thinkingConfigFor(
    model: String,
    thinkingLevel: ThinkingLevel,
    includeThoughts: Boolean,
): GeminiThinkingConfig? {
    val supportsMinimal = supportsMinimalThinking(model)
    if (!supportsMinimal && !supportsFlashThinking(model)) return null

    val mappedLevel = mappedThinkingLevel(thinkingLevel, supportsMinimal)
    val thoughtsFlag = if (includeThoughts && thinkingLevel != ThinkingLevel.OFF) true else null
    if (mappedLevel == null && thoughtsFlag == null) return null
    return GeminiThinkingConfig(thinkingLevel = mappedLevel, includeThoughts = thoughtsFlag)
}

private fun mappedThinkingLevel(thinkingLevel: ThinkingLevel, supportsMinimal: Boolean): String? =
    when (thinkingLevel) {
        ThinkingLevel.AUTO -> null
        ThinkingLevel.OFF -> if (supportsMinimal) LEVEL_MINIMAL else LEVEL_LOW
        ThinkingLevel.LOW -> LEVEL_LOW
        ThinkingLevel.MEDIUM -> LEVEL_MEDIUM
        ThinkingLevel.HIGH -> LEVEL_HIGH
    }

/**
 * Replays the exact payload Gemini produced, which preserves details the portable fields cannot
 * carry, such as thought signatures.
 *
 * A payload written by a different provider is meaningless here, so it is ignored and the
 * message is rebuilt from the portable fields instead. Messages recorded before providers were
 * distinguished carry no id and are assumed to be Gemini's.
 */
private fun decodeOwnPayload(message: LlmMessage): GeminiContent? {
    val raw = message.rawProviderData ?: return null
    val providerId = message.providerId
    if (providerId != null && providerId != LlmProvider.Gemini.id) return null

    return try {
        GeminiRequestMapper.json.decodeFromString<GeminiContent>(raw)
    } catch (expected: Exception) {
        null
    }
}

private fun fallbackContent(message: LlmMessage): GeminiContent = when {
    message.toolCalls.isNotEmpty() -> GeminiContent(
        role = message.role,
        parts = message.toolCalls.map { call ->
            GeminiPart(functionCall = GeminiFunctionCall(name = call.name, args = call.args))
        }
    )

    else -> GeminiContent(role = message.role, parts = listOf(GeminiPart(text = message.content)))
}
