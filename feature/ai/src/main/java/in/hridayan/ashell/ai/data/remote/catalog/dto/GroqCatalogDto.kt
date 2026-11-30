package `in`.hridayan.ashell.ai.data.remote.catalog.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class GroqCatalogResponse(
    val data: List<GroqModelDto> = emptyList(),
)

@Serializable
internal data class GroqModelDto(
    val id: String,
    val created: Long? = null,
    @SerialName("owned_by") val ownedBy: String? = null,
)
