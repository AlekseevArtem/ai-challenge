package ru.alekseev.myapplication.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import ru.alekseev.myapplication.config.RAGConfig
import ru.alekseev.myapplication.core.common.logTag
import ru.alekseev.myapplication.domain.rag.ChunkRelevanceFilter
import ru.alekseev.myapplication.domain.rag.SimilarityThresholdFilter

/**
 * Handler for RAG (Retrieval Augmented Generation) tool.
 * Executes search_codebase tool when called by Claude.
 */
class RAGToolHandler(
    private val documentRetriever: ru.alekseev.myapplication.domain.gateway.DocumentRetriever,
    private val config: RAGConfig
) : BuiltInToolHandler {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Handle the search_codebase tool call (BuiltInToolHandler implementation).
     *
     * Expected input format:
     * {
     *   "query": "search query string",
     *   "top_k": 10  // optional, defaults to config.topK
     * }
     *
     * Returns formatted JSON with search results.
     */
    override suspend fun callTool(arguments: JsonObject?): String {
        return withContext(Dispatchers.IO) {
            try {
                val query = arguments?.get("query")?.toString()
                    ?.removeSurrounding("\"")
                    ?.trim()

                if (query.isNullOrBlank()) {
                    return@withContext buildJsonError("Query is required and cannot be empty")
                }

                val topK = arguments?.get("top_k")?.toString()?.toIntOrNull()
                    ?: config.topK

                println("$logTag [RAG Tool] Searching for: '$query' (topK=$topK)")

                // Execute search
                val results = documentRetriever.search(
                    query = query,
                    topK = topK,
                    filter = null  // No filtering in tool mode
                )

                println("$logTag [RAG Tool] Found ${results.size} results")

                if (results.isEmpty()) {
                    return@withContext buildJsonObject {
                        put("status", "no_results")
                        put("query", query)
                        put("message", "No relevant code found in the project")
                    }.toString()
                }

                // Format results as JSON
                buildJsonObject {
                    put("status", "success")
                    put("query", query)
                    put("results_count", results.size)
                    putJsonArray("results") {
                        results.forEach { result ->
                            add(buildJsonObject {
                                put("file_path", result.filePath)
                                put("content", result.content)
                                put("similarity", result.similarity)
                                put("file_type", result.fileType)
                                put("start_token", result.startToken)
                                put("end_token", result.endToken)
                            })
                        }
                    }
                }.toString()

            } catch (e: Exception) {
                println("$logTag [RAG Tool] Error: ${e.message}")
                e.printStackTrace()
                buildJsonError("Search failed: ${e.message}")
            }
        }
    }

    private fun buildJsonError(message: String): String {
        return buildJsonObject {
            put("status", "error")
            put("error", message)
        }.toString()
    }

    companion object {
        const val TOOL_NAME = "search_codebase"

        /**
         * Get the tool definition for Claude API.
         */
        fun getToolDefinition(): ToolDefinition {
            return ToolDefinition(
                name = TOOL_NAME,
                description = """
                    Search the project codebase for relevant code snippets.
                    Use this tool when you need to find specific code, functions, or implementations in the project.

                    Examples:
                    - "How is authentication implemented?"
                    - "Find database connection code"
                    - "Show me the WebSocket implementation"
                """.trimIndent(),
                inputSchema = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("query", buildJsonObject {
                            put("type", "string")
                            put("description", "The search query to find relevant code")
                        })
                        put("top_k", buildJsonObject {
                            put("type", "number")
                            put("description", "Number of results to return (default: 10)")
                            put("default", 10)
                        })
                    })
                    put("required", buildJsonArray { add("query") })
                }
            )
        }
    }
}
