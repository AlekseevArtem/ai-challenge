@file:OptIn(ExperimentalTime::class)

package ru.alekseev.myapplication.data.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * DTO for communication between frontend and backend via WebSocket
 * This DTO is used both on client and server side
 */
@Serializable
data class ChatMessageDto(
    val id: String,
    val content: String,
    val sender: MessageSender,
    val timestamp: Long = Clock.System.now().toEpochMilliseconds(),
    val messageInfo: MessageInfoDto? = null,
    val usedRag: Boolean? = null
)

@Serializable
enum class MessageSender {
    USER,
    ASSISTANT
}

@Serializable
sealed interface RagModeDto {
    @Serializable
    @SerialName("disabled")
    data object Disabled : RagModeDto

    @Serializable
    @SerialName("enabled")
    data object Enabled : RagModeDto

    @Serializable
    @SerialName("enabled_with_filtering")
    data class EnabledWithFiltering(val threshold: Double) : RagModeDto
}

@Serializable
data class ChatRequestDto(
    val message: String,
    val ragMode: RagModeDto = RagModeDto.Disabled
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface ChatResponseDto {
    @Serializable
    @SerialName("loading")
    data object Loading : ChatResponseDto

    @Serializable
    @SerialName("data")
    data class Data(val message: ChatMessageDto) : ChatResponseDto

    @Serializable
    @SerialName("error")
    data class Error(val error: String) : ChatResponseDto

    @Serializable
    @SerialName("history")
    data class History(val messages: List<ChatMessageDto>) : ChatResponseDto

    @Serializable
    @SerialName("alert")
    data class Alert(val alert: UserAlertDto) : ChatResponseDto

    @Serializable
    @SerialName("cleared")
    data object Cleared : ChatResponseDto

    @Serializable
    @SerialName("commands")
    data class Commands(val commands: List<CommandInfoDto>) : ChatResponseDto
}

/**
 * Information about a slash command
 */
@Serializable
data class CommandInfoDto(
    val name: String,
    val description: String,
    val usage: String  // e.g., "/help [question]"
)

@Serializable
data class MessageInfoDto(
    val inputTokens: Int,
    val outputTokens: Int,
    val responseTimeMs: Long,
    val model: String,
    val cost: Double,
    val ragChunks: List<RagChunkInfoDto>? = null,
    val toolCalls: List<ToolCallInfoDto>? = null,
    val ragStatistics: RagStatisticsDto? = null
)

/**
 * Information about a RAG chunk used to generate the response.
 * Contains provenance data for answer transparency.
 */
@Serializable
data class RagChunkInfoDto(
    val filePath: String,
    val fileName: String,
    val similarity: Double,
    val chunkPreview: String,
    val startToken: Int,
    val endToken: Int
)

/**
 * Information about a tool call made during response generation.
 * Tracks MCP tool invocations for debugging and transparency.
 */
@Serializable
data class ToolCallInfoDto(
    val toolName: String,
    val mcpServer: String,
    val input: JsonElement,
    val timestamp: Long
)

/**
 * Statistics about RAG usage for this response.
 * Provides context about retrieval and filtering.
 */
@Serializable
data class RagStatisticsDto(
    val enabled: Boolean,
    val retrievedChunks: Int,
    val filtersApplied: Boolean,
    val filterThreshold: Double? = null
)