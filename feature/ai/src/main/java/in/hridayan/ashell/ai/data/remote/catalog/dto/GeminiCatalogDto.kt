package `in`.hridayan.ashell.ai.data.remote.catalog.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class GeminiCatalogResponse(
    val models: List<GeminiModelDto> = emptyList(),
)

@Serializable
internal data class GeminiModelDto(
    val name: String,
    val baseModelId: String? = null,
    val version: String? = null,
    val supportedGenerationMethods: List<String> = emptyList(),
)
