package ru.alekseev.myapplication.service

import kotlinx.serialization.json.JsonObject
import ru.alekseev.myapplication.core.common.ClaudeRoles
import ru.alekseev.myapplication.core.common.logTag
import ru.alekseev.myapplication.data.dto.ClaudeContent
import ru.alekseev.myapplication.data.dto.ClaudeMessage
import ru.alekseev.myapplication.data.dto.ClaudeMessageContent
import ru.alekseev.myapplication.data.dto.ClaudeRequest
import ru.alekseev.myapplication.data.dto.ClaudeResponse
import ru.alekseev.myapplication.domain.observability.ConversationMetricsCollector
import kotlin.system.measureTimeMillis

/**
 * Result of a multi-turn conversation orchestration.
 * Contains the final response and all tool calls that were executed.
 */
data class ConversationOrchestrationResult(
    val finalResponse: ClaudeResponse,
    val toolCalls: List<ToolCallInfo>
)

/**
 * Information about a single tool call executed during orchestration.
 */
data class ToolCallInfo(
    val toolName: String,
    val mcpServer: String,
    val input: JsonObject?,
    val timestamp: Long
)

/**
 * Orchestrates multi-turn conversations with Claude API.
 * Handles tool use loops where Claude requests tools, executes them,
 * and continues the conversation with results.
 *
 * Responsibilities:
 * - Managing conversation state across multiple turns
 * - Detecting and handling tool_use stop reasons
 * - Executing tools via MCP
 * - Building conversation history with tool results
 * - Recording metrics for tool execution and performance
 */
class ConversationOrchestrator(
    private val mcpManager: MCPManager,
    private val conversationMetrics: ConversationMetricsCollector
) {
    /**
     * Execute a multi-turn conversation with tool use support.
     * Continues the conversation until Claude stops requesting tools.
     *
     * @param initialRequest The initial request with messages and tools
     * @param executeRequest Function to execute a single API request (handles HTTP, retry, etc.)
     * @return ConversationOrchestrationResult containing final response and all tool calls
     */
    suspend fun orchestrateConversation(
        initialRequest: ClaudeRequest,
        executeRequest: suspend (ClaudeRequest) -> ClaudeResponse
    ): ConversationOrchestrationResult {
        var currentRequest = initialRequest
        val conversationMessages = initialRequest.messages.toMutableList()
        val allToolCalls = mutableListOf<ToolCallInfo>()
        var iterationCount = 0

        println("$logTag Starting conversation loop...")

        while (true) {
            iterationCount++
            println("$logTag ===== Iteration $iterationCount =====")
            println("$logTag Sending request to Claude API...")
            println("$logTag Current conversation has ${conversationMessages.size} messages")

            val response = executeRequest(currentRequest)

            // Check if response contains tool_use
            val toolUses = response.content?.filter { it.type == "tool_use" } ?: emptyList()
            println("$logTag Found ${toolUses.size} tool_use blocks in response")

            if (toolUses.isEmpty() || response.stopReason != "tool_use") {
                // No tool calls, return the response
                println("$logTag No more tool calls. Stop reason: ${response.stopReason}")
                println("$logTag Returning final response after $iterationCount iteration(s)")
                return ConversationOrchestrationResult(
                    finalResponse = response,
                    toolCalls = allToolCalls
                )
            }

            println("$logTag Processing ${toolUses.size} tool use(s): ${toolUses.map { it.name }}")

            // Add assistant's response to conversation
            println("$logTag Adding assistant response to conversation history")
            conversationMessages.add(
                ClaudeMessage(
                    role = ClaudeRoles.ASSISTANT,
                    content = ClaudeMessageContent.ContentBlocks(response.content ?: emptyList())
                )
            )

            // Execute tool calls and collect info
            println("$logTag Executing ${toolUses.size} tool call(s)...")
            val (toolResults, toolCallInfos) = executeToolsAndCollectInfo(toolUses)
            allToolCalls.addAll(toolCallInfos)

            // Add tool results to conversation
            println("$logTag Adding ${toolResults.size} tool result(s) to conversation")
            conversationMessages.add(
                ClaudeMessage(
                    role = ClaudeRoles.USER,
                    content = ClaudeMessageContent.ContentBlocks(toolResults)
                )
            )

            // Continue conversation with tool results
            println("$logTag Continuing conversation with updated messages")
            currentRequest = currentRequest.copy(messages = conversationMessages)
        }
    }

    /**
     * Execute all tool calls and return their results.
     * Also collects tool call info for provenance tracking.
     */
    private suspend fun executeToolsAndCollectInfo(toolUses: List<ClaudeContent>): Pair<List<ClaudeContent>, List<ToolCallInfo>> {
        val toolResults = mutableListOf<ClaudeContent>()
        val toolCallInfos = mutableListOf<ToolCallInfo>()
        val timestamp = System.currentTimeMillis()

        for ((index, toolUse) in toolUses.withIndex()) {
            val toolName = toolUse.name
            val toolInput = toolUse.input
            val toolUseId = toolUse.id

            if (toolName == null || toolUseId == null) {
                println("$logTag WARNING: Tool use ${index + 1} missing name or id, skipping")
                continue
            }

            try {
                println("$logTag [${index + 1}/${toolUses.size}] Calling tool: $toolName")
                println("$logTag Tool input: $toolInput")

                // Measure tool execution time
                var result: String
                val toolDuration = measureTimeMillis {
                    result = mcpManager.callTool(toolName, toolInput)
                }

                val truncatedResult = if (result.length > 200) {
                    "${result.take(200)}... (${result.length} chars total)"
                } else {
                    result
                }
                println("$logTag Tool $toolName completed successfully")
                println("$logTag Tool result: $truncatedResult")

                // Record successful tool call
                conversationMetrics.recordToolCall(toolName, success = true, toolDuration, errorMessage = null)

                // Collect tool call info
                val mcpServer = mcpManager.getServerForTool(toolName) ?: "unknown"
                toolCallInfos.add(
                    ToolCallInfo(
                        toolName = toolName,
                        mcpServer = mcpServer,
                        input = toolInput,
                        timestamp = timestamp
                    )
                )

                toolResults.add(
                    ClaudeContent(
                        type = "tool_result",
                        toolUseId = toolUseId,
                        content = kotlinx.serialization.json.JsonPrimitive(result)
                    )
                )
            } catch (e: Exception) {
                println("$logTag ERROR: Tool $toolName failed with error: ${e.message}")
                e.printStackTrace()

                // Record failed tool call
                conversationMetrics.recordToolCall(toolName, success = false, 0, errorMessage = e.message)

                toolResults.add(
                    ClaudeContent(
                        type = "tool_result",
                        toolUseId = toolUseId,
                        content = kotlinx.serialization.json.JsonPrimitive("Error: ${e.message}"),
                        isError = true
                    )
                )
            }
        }

        return Pair(toolResults, toolCallInfos)
    }
}
