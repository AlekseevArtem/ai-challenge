package ru.alekseev.myapplication.feature.main.domain.entity

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Domain model for tool call information.
 * Tracks MCP tool invocations for transparency and debugging.
 */
@Serializable
data class ToolCallInfo(
    val toolName: String,
    val mcpServer: String,
    val input: JsonElement,
    val timestamp: Long
)
