package ru.alekseev.myapplication.domain.context

import ru.alekseev.myapplication.core.common.ClaudeRoles
import ru.alekseev.myapplication.data.dto.ClaudeMessage
import ru.alekseev.myapplication.data.dto.ClaudeMessageContent
import ru.alekseev.myapplication.domain.entity.RagMode
import ru.alekseev.myapplication.domain.gateway.DocumentRetriever
import ru.alekseev.myapplication.domain.model.UserId
import ru.alekseev.myapplication.domain.observability.RAGMetricsCollector
import ru.alekseev.myapplication.domain.rag.SimilarityThresholdFilter
import ru.alekseev.myapplication.core.common.logTag
import ru.alekseev.myapplication.usecase.FormatRAGContextUseCase
import kotlin.system.measureTimeMillis

/**
 * Provides RAG (Retrieval Augmented Generation) context from codebase.
 *
 * Searches for relevant code chunks based on the current message and
 * formats them into context for the LLM.
 *
 * Supports two modes:
 * - Enabled: Return top-K results without filtering
 * - EnabledWithFiltering: Apply similarity threshold filter
 *
 * Format: User message with formatted code chunks + Assistant acknowledgment
 *
 * Integrated with RAGMetricsCollector for observability.
 */
class RAGContextSource(
    private val documentRetriever: DocumentRetriever,
    private val formatRAGContextUseCase: FormatRAGContextUseCase,
    private val ragMetrics: RAGMetricsCollector,
    private val topK: Int = 3
) : ContextSource {
    override suspend fun getContext(
        userId: UserId,
        currentMessage: String,
        ragMode: RagMode
    ): ContextResult {
        when (ragMode) {
            is RagMode.Disabled -> {
                // No RAG context
                ragMetrics.recordSkipped("RAG disabled by user")
                return ContextResult(
                    messages = emptyList(),
                    provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                        ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                            enabled = false,
                            retrievedChunks = 0,
                            filtersApplied = false
                        )
                    )
                )
            }
            is RagMode.Enabled -> {
                // RAG without filtering
                if (!documentRetriever.isReady()) {
                    println("$logTag Document retriever not ready, skipping RAG")
                    ragMetrics.recordSkipped("Document retriever not ready")
                    return ContextResult(
                        messages = emptyList(),
                        provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                            ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                                enabled = true,
                                retrievedChunks = 0,
                                filtersApplied = false
                            )
                        )
                    )
                }

                println("$logTag RAG enabled without filtering")

                // Measure retrieval time
                var searchResults: List<ru.alekseev.myapplication.domain.model.SearchResult>
                val retrievalDuration = measureTimeMillis {
                    searchResults = documentRetriever.search(currentMessage, topK = topK, filter = null)
                }

                ragMetrics.recordRetrieval(currentMessage, searchResults, retrievalDuration, filter = null)

                val ragContext = formatRAGContextUseCase(searchResults)

                if (ragContext.isBlank()) {
                    ragMetrics.recordSkipped("No results from search")
                    return ContextResult(
                        messages = emptyList(),
                        provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                            ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                                enabled = true,
                                retrievedChunks = 0,
                                filtersApplied = false
                            )
                        )
                    )
                }

                ragMetrics.recordContextInjection(ragContext.length, searchResults.size, wasFiltered = false)

                // Convert search results to provenance
                val ragChunks = searchResults.map { result ->
                    val fileName = result.filePath.substringAfterLast('/')
                    val preview = if (result.content.length > 200) {
                        result.content.take(200) + "..."
                    } else {
                        result.content
                    }
                    ru.alekseev.myapplication.domain.model.RagChunkProvenance(
                        filePath = result.filePath,
                        fileName = fileName,
                        similarity = result.similarity,
                        chunkPreview = preview,
                        startToken = result.startToken,
                        endToken = result.endToken
                    )
                }

                return ContextResult(
                    messages = listOf(
                        ClaudeMessage(
                            role = ClaudeRoles.USER,
                            content = ClaudeMessageContent.Text(ragContext)
                        ),
                        ClaudeMessage(
                            role = ClaudeRoles.ASSISTANT,
                            content = ClaudeMessageContent.Text("I understand. I'll use this context from the project codebase to answer your question.")
                        )
                    ),
                    provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                        ragChunks = ragChunks,
                        ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                            enabled = true,
                            retrievedChunks = searchResults.size,
                            filtersApplied = false
                        )
                    )
                )
            }
            is RagMode.EnabledWithFiltering -> {
                // RAG with similarity threshold filtering
                if (!documentRetriever.isReady()) {
                    println("$logTag Document retriever not ready, skipping RAG")
                    ragMetrics.recordSkipped("Document retriever not ready")
                    return ContextResult(
                        messages = emptyList(),
                        provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                            ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                                enabled = true,
                                retrievedChunks = 0,
                                filtersApplied = true,
                                filterThreshold = ragMode.threshold
                            )
                        )
                    )
                }

                println("$logTag RAG enabled with filtering (threshold: ${ragMode.threshold})")
                val filter = SimilarityThresholdFilter(ragMode.threshold)

                // Measure retrieval time
                var searchResults: List<ru.alekseev.myapplication.domain.model.SearchResult>
                val retrievalDuration = measureTimeMillis {
                    searchResults = documentRetriever.search(currentMessage, topK = topK, filter = filter)
                }

                ragMetrics.recordRetrieval(currentMessage, searchResults, retrievalDuration, filter = "SimilarityThreshold(${ragMode.threshold})")

                val ragContext = formatRAGContextUseCase(searchResults)

                if (ragContext.isBlank()) {
                    println("$logTag No chunks passed the similarity threshold, proceeding without RAG context")
                    ragMetrics.recordSkipped("No results passed similarity threshold ${ragMode.threshold}")
                    return ContextResult(
                        messages = emptyList(),
                        provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                            ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                                enabled = true,
                                retrievedChunks = 0,
                                filtersApplied = true,
                                filterThreshold = ragMode.threshold
                            )
                        )
                    )
                }

                ragMetrics.recordContextInjection(ragContext.length, searchResults.size, wasFiltered = true)

                // Convert search results to provenance
                val ragChunks = searchResults.map { result ->
                    val fileName = result.filePath.substringAfterLast('/')
                    val preview = if (result.content.length > 200) {
                        result.content.take(200) + "..."
                    } else {
                        result.content
                    }
                    ru.alekseev.myapplication.domain.model.RagChunkProvenance(
                        filePath = result.filePath,
                        fileName = fileName,
                        similarity = result.similarity,
                        chunkPreview = preview,
                        startToken = result.startToken,
                        endToken = result.endToken
                    )
                }

                return ContextResult(
                    messages = listOf(
                        ClaudeMessage(
                            role = ClaudeRoles.USER,
                            content = ClaudeMessageContent.Text(ragContext)
                        ),
                        ClaudeMessage(
                            role = ClaudeRoles.ASSISTANT,
                            content = ClaudeMessageContent.Text("I understand. I'll use this filtered context from the project codebase to answer your question.")
                        )
                    ),
                    provenance = ru.alekseev.myapplication.domain.model.MessageProvenance(
                        ragChunks = ragChunks,
                        ragStatistics = ru.alekseev.myapplication.domain.model.RagStatisticsProvenance(
                            enabled = true,
                            retrievedChunks = searchResults.size,
                            filtersApplied = true,
                            filterThreshold = ragMode.threshold
                        )
                    )
                )
            }
        }
    }
}
