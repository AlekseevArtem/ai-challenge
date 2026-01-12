package ru.alekseev.myapplication.service

import kotlinx.serialization.json.JsonObject

/**
 * Tool definition for built-in tools.
 * Used to define tools that are handled locally without an external MCP server.
 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val inputSchema: JsonObject
)
