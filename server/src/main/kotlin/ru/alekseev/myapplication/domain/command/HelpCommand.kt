package ru.alekseev.myapplication.domain.command

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import ru.alekseev.myapplication.core.common.logTag
import ru.alekseev.myapplication.domain.gateway.DocumentRetriever
import ru.alekseev.myapplication.domain.model.SearchResult
import ru.alekseev.myapplication.service.MCPManager

/**
 * Command to get help with the project using RAG.
 */
class HelpCommand(
    private val documentRetriever: DocumentRetriever,
    private val mcpManager: MCPManager
) : Command {
    override val name: String = "help"
    override val description: String = "Get help with the project (e.g., /help How do I build the app?)"

    companion object {
        private const val TOP_K = 5
        private val logTag = "HelpCommand"
    }

    override suspend fun execute(args: String, context: CommandContext): CommandResult {
        val question = args.trim()

        // Empty question - show help menu
        if (question.isEmpty()) {
            return CommandResult.Success(
                responseType = ResponseType.HELP,
                data = mapOf(
                    "answer" to getHelpMenu(),
                    "sources" to emptyList<String>(),
                    "gitContext" to emptyMap<String, String>()
                )
            )
        }

        println("$logTag Processing /help: $question")

        return try {
            coroutineScope {
                // Step 1: Retrieve relevant documentation using RAG
                val ragResults = async {
                    try {
                        documentRetriever.search(query = question, topK = TOP_K)
                    } catch (e: Exception) {
                        println("$logTag RAG retrieval failed: ${e.message}")
                        emptyList()
                    }
                }

                // Step 2: Get git context if available
                val gitContext = async {
                    try {
                        getGitContext()
                    } catch (e: Exception) {
                        println("$logTag Git context retrieval failed: ${e.message}")
                        null
                    }
                }

                val searchResults = ragResults.await()
                val gitInfo = gitContext.await()

                // Step 3: Build answer
                val answer = buildAnswer(question, searchResults, gitInfo)

                // Step 4: Format sources
                val sources = searchResults.map { result ->
                    mapOf(
                        "filePath" to result.filePath,
                        "similarity" to result.similarity,
                        "preview" to result.content.take(200)
                    )
                }

                CommandResult.Success(
                    responseType = ResponseType.HELP,
                    data = mapOf(
                        "answer" to answer,
                        "sources" to sources,
                        "gitContext" to (gitInfo?.toMap() ?: emptyMap())
                    )
                )
            }
        } catch (e: Exception) {
            println("$logTag Failed to generate answer: ${e.message}")
            e.printStackTrace()
            CommandResult.Error("Failed to get help: ${e.message}")
        }
    }

    private fun buildAnswer(
        question: String,
        searchResults: List<SearchResult>,
        gitContext: GitContextInfo?,
    ): String {
        val sb = StringBuilder()

        if (searchResults.isEmpty()) {
            val noDocsMsg = "К сожалению, я не нашёл релевантной документации для ответа на этот вопрос."
            sb.append("$noDocsMsg\n\n")
        } else {
            sb.append("Based on the project documentation:\n\n")

            searchResults.forEach { result ->
                sb.append("**${result.filePath}**\n")
                sb.append("${result.content.take(500)}\n\n")
            }
        }

        // Add git context if available
        if (gitContext != null && gitContext.status != "Clean") {
            val gitInfo = "\n**Текущее состояние Git:**\n"
            sb.append(gitInfo)
            sb.append("- Branch: ${gitContext.branch}\n")
            if (gitContext.status.isNotBlank()) {
                sb.append("- Status: ${gitContext.status}\n")
            }
        }

        return sb.toString()
    }

    private suspend fun getGitContext(): GitContextInfo? {
        return try {
            val branchResult = mcpManager.callTool("git_branch", null)
            val statusResult = mcpManager.callTool("git_status", null)
            val logResult = mcpManager.callTool("git_log", null)

            val branch = branchResult.substringAfter("Current branch: ").trim()
            val hasChanges = !statusResult.contains("Working tree clean")
            val commits = logResult.lines().filter { it.isNotBlank() }.take(5)

            GitContextInfo(
                branch = branch,
                status = if (hasChanges) "Modified" else "Clean",
                recentCommits = commits
            )
        } catch (e: Exception) {
            println("$logTag Failed to get git context: ${e.message}")
            null
        }
    }

    private fun getHelpMenu(): String {
        return """
            |📚 Команды проекта:
            |
            |• `/help [вопрос]` - Задать вопрос о проекте
            |• `/clear` - Очистить историю чата
            |
            |**Примеры вопросов:**
            |• Как устроена архитектура проекта?
            |• Как собрать Android приложение?
            |• Какие конвенции кода используются?
            |• Как работает RAG система?
            |• Какие MCP инструменты доступны?
            |
            |Тип `/help [ваш вопрос]` чтобы получить помощь.
            """.trimMargin()
    }

    private fun GitContextInfo.toMap(): Map<String, Any> = mapOf(
        "branch" to branch,
        "status" to status,
        "recentCommits" to recentCommits
    )
}

/**
 * Git context information (local data class, not domain entity)
 */
private data class GitContextInfo(
    val branch: String,
    val status: String,
    val recentCommits: List<String>
)
