package ru.alekseev.myapplication.domain.model

/**
 * Provenance data collected during message processing.
 * Contains information about RAG chunks and tool calls for transparency.
 */
data class MessageProvenance(
    val ragChunks: List<RagChunkProvenance> = emptyList(),
    val ragStatistics: RagStatisticsProvenance? = null
)

/**
 * Provenance information for a single RAG chunk.
 */
data class RagChunkProvenance(
    val filePath: String,
    val fileName: String,
    val similarity: Double,
    val chunkPreview: String,
    val startToken: Int,
    val endToken: Int
)

/**
 * Statistics about RAG usage.
 */
data class RagStatisticsProvenance(
    val enabled: Boolean,
    val retrievedChunks: Int,
    val filtersApplied: Boolean,
    val filterThreshold: Double? = null
)

/**
 * Information about a tool call made during response generation.
 */
data class ToolCallProvenance(
    val toolName: String,
    val mcpServer: String,
    val input: kotlinx.serialization.json.JsonElement,
    val timestamp: Long
)
