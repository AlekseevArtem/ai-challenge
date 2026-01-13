@file:OptIn(ExperimentalUuidApi::class)

package ru.alekseev.myapplication.routing

import io.ktor.server.routing.Route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.consumeEach
import kotlinx.serialization.json.Json
import org.koin.java.KoinJavaComponent.inject
import ru.alekseev.myapplication.core.common.ApiEndpoints
import ru.alekseev.myapplication.core.common.ChatConstants
import ru.alekseev.myapplication.data.dto.*
import ru.alekseev.myapplication.domain.entity.RagMode
import ru.alekseev.myapplication.domain.exception.DomainException
import ru.alekseev.myapplication.domain.exception.GatewayException
import ru.alekseev.myapplication.domain.exception.ValidationException
import ru.alekseev.myapplication.domain.model.UserId
import ru.alekseev.myapplication.mapper.toMessagePairDtos
import ru.alekseev.myapplication.usecase.HandleSummarizationUseCase
import ru.alekseev.myapplication.usecase.LoadChatHistoryUseCase
import ru.alekseev.myapplication.usecase.ProcessUserMessageUseCase
import ru.alekseev.myapplication.domain.command.CommandProcessor
import ru.alekseev.myapplication.domain.command.CommandContext
import ru.alekseev.myapplication.core.common.logTag
import ru.alekseev.myapplication.service.WebSocketManager
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * WebSocket route for chat functionality.
 * Handles:
 * - Loading and sending chat history on connection
 * - Receiving user messages
 * - Automatic summarization when threshold is reached
 * - Processing messages through Claude API
 * - Sending responses back to client
 */
fun Route.chatRouting() {
    // Inject dependencies
    val json: Json by inject(Json::class.java)
    val loadChatHistoryUseCase: LoadChatHistoryUseCase by inject(LoadChatHistoryUseCase::class.java)
    val handleSummarizationUseCase: HandleSummarizationUseCase by inject(HandleSummarizationUseCase::class.java)
    val processUserMessageUseCase: ProcessUserMessageUseCase by inject(ProcessUserMessageUseCase::class.java)
    val commandProcessor: CommandProcessor by inject(CommandProcessor::class.java)
    val webSocketManager: WebSocketManager by inject(WebSocketManager::class.java)

    webSocket(ApiEndpoints.CHAT) {
        val userId = UserId(ChatConstants.DEFAULT_USER_ID)
        val connectionId = Uuid.random().toString()

        // Register this connection
        webSocketManager.registerConnection(connectionId, this)

        try {
            println("$logTag New WebSocket connection established")

            // Send available commands on connection
            val commands = commandProcessor.getRegisteredCommands()
            println("$logTag CommandProcessor has ${commands.size} registered commands")

            val commandDtos = commands.map { command ->
                ru.alekseev.myapplication.data.dto.CommandInfoDto(
                    name = command.name,
                    description = command.description,
                    usage = "/${command.name}"
                )
            }
            println("$logTag Sending ${commandDtos.size} commands to client: ${commandDtos.map { it.name }}")

            val commandsResponse = ChatResponseDto.Commands(commands = commandDtos)
            println("$logTag Commands response created: $commandsResponse")

            val jsonString = try {
                json.encodeToString(ChatResponseDto.serializer(), commandsResponse)
            } catch (e: Exception) {
                println("$logTag Failed to serialize Commands: ${e.message}")
                e.printStackTrace()
                throw e
            }
            println("$logTag Commands JSON: $jsonString")

            send(Frame.Text(jsonString))
            println("$logTag Commands sent successfully")

            // Load and send chat history on connection
            val historyMessages = loadChatHistoryUseCase(userId)
            if (historyMessages.isNotEmpty()) {
                send(
                    Frame.Text(
                        json.encodeToString(
                            ChatResponseDto.serializer(),
                            ChatResponseDto.History(historyMessages)
                        )
                    )
                )
            }

            // Process incoming messages
            incoming.consumeEach { frame ->
                if (frame is Frame.Text) {
                    val text = frame.readText()

                    try {
                        val request = json.decodeFromString<ChatRequestDto>(text)

                        // Process slash commands using CommandProcessor
                        val commandResult = commandProcessor.process(
                            message = request.message,
                            context = CommandContext(
                                userId = userId.value,
                            )
                        )

                        when (commandResult) {
                            is ru.alekseev.myapplication.domain.command.CommandResult.NotACommand -> {
                                // Normal message processing - continue below
                            }
                            is ru.alekseev.myapplication.domain.command.CommandResult.Success -> {
                                // Command executed successfully
                                when (commandResult.responseType) {
                                    ru.alekseev.myapplication.domain.command.ResponseType.CLEARED -> {
                                        send(
                                            Frame.Text(
                                                json.encodeToString(
                                                    ChatResponseDto.serializer(),
                                                    ChatResponseDto.Cleared
                                                )
                                            )
                                        )
                                    }
                                    ru.alekseev.myapplication.domain.command.ResponseType.HELP -> {
                                        val answer = commandResult.data["answer"] as String
                                        val sources = commandResult.data["sources"] as? List<*>
                                        val gitContext = commandResult.data["gitContext"] as? Map<*, *>

                                        // Format help response as a regular message
                                        val helpText = buildHelpResponseText(answer, sources, gitContext)

                                        send(
                                            Frame.Text(
                                                json.encodeToString(
                                                    ChatResponseDto.serializer(),
                                                    ChatResponseDto.Data(
                                                        message = ChatMessageDto(
                                                            id = kotlin.uuid.Uuid.random().toString(),
                                                            content = helpText,
                                                            sender = MessageSender.ASSISTANT,
                                                            timestamp = System.currentTimeMillis(),
                                                            messageInfo = null
                                                        )
                                                    )
                                                )
                                            )
                                        )
                                    }
                                    else -> {
                                        // Other response types
                                        send(
                                            Frame.Text(
                                                json.encodeToString(
                                                    ChatResponseDto.serializer(),
                                                    ChatResponseDto.Data(
                                                        message = ChatMessageDto(
                                                            id = kotlin.uuid.Uuid.random().toString(),
                                                            content = "Command executed successfully",
                                                            sender = MessageSender.ASSISTANT,
                                                            timestamp = System.currentTimeMillis()
                                                        )
                                                    )
                                                )
                                            )
                                        )
                                    }
                                }
                                return@consumeEach
                            }
                            is ru.alekseev.myapplication.domain.command.CommandResult.Error -> {
                                send(
                                    Frame.Text(
                                        json.encodeToString(
                                            ChatResponseDto.serializer(),
                                            ChatResponseDto.Error(error = commandResult.message)
                                        )
                                    )
                                )
                                return@consumeEach
                            }
                        }

                        // Normal message processing continues here...

                        // Send loading state
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Loading
                                )
                            )
                        )

                        // Handle summarization if needed
                        handleSummarizationUseCase(userId)

                        // Convert RagModeDto to domain RagMode
                        val ragMode = when (val dto = request.ragMode) {
                            is RagModeDto.Disabled -> RagMode.Disabled
                            is RagModeDto.Enabled -> RagMode.Enabled
                            is RagModeDto.EnabledWithFiltering -> RagMode.EnabledWithFiltering(dto.threshold)
                        }

                        // Process user message and get response (returns domain Message)
                        val result = processUserMessageUseCase(request.message, userId, ragMode)

                        // Convert domain Message to DTOs for sending to client
                        val (userMessageDto, assistantMessageDto) = result.message.toMessagePairDtos(
                            messageInfo = result.messageInfo,
                            usedRag = result.usedRag
                        )

                        // Send user message
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Data(message = userMessageDto)
                                )
                            )
                        )

                        // Send assistant response
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Data(message = assistantMessageDto)
                                )
                            )
                        )

                    } catch (e: ValidationException) {
                        // Client sent invalid data
                        println("$logTag Validation error: ${e.message}")
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Error(error = "Invalid input: ${e.message}")
                                )
                            )
                        )
                    } catch (e: GatewayException) {
                        // External service (Claude API, RAG) failed
                        println("$logTag Gateway error: ${e.message}")
                        e.printStackTrace()
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Error(error = "Service unavailable: ${e.message}")
                                )
                            )
                        )
                    } catch (e: DomainException) {
                        // Other domain errors
                        println("$logTag Domain error: ${e.message}")
                        e.printStackTrace()
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Error(error = e.message ?: "Unknown error")
                                )
                            )
                        )
                    } catch (e: Exception) {
                        // Unexpected infrastructure errors
                        println("$logTag Unexpected error: ${e.message}")
                        e.printStackTrace()
                        send(
                            Frame.Text(
                                json.encodeToString(
                                    ChatResponseDto.serializer(),
                                    ChatResponseDto.Error(error = "Internal server error: ${e.message ?: "Unknown error"}")
                                )
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            // Unregister connection when WebSocket closes
            webSocketManager.unregisterConnection(connectionId)
        }
    }
}

private fun buildHelpResponseText(
    answer: String,
    sources: List<*>?,
    gitContext: Map<*, *>?
): String {
    val sb = StringBuilder()
    sb.append(answer)
    sb.append("\n\n---\n\n")

    if (sources != null && sources.isNotEmpty()) {
        sb.append("**Sources:**\n")
        @Suppress("UNCHECKED_CAST")
        val sourceList = sources as List<Map<String, Any?>>
        sourceList.forEach { source ->
            val filePath = source["filePath"] as? String ?: "Unknown"
            val similarity = source["similarity"] as? Double ?: 0.0
            sb.append("• $filePath (similarity: ${"%.2f".format(similarity)})\n")
        }
    }

    if (gitContext != null && gitContext.isNotEmpty()) {
        sb.append("\n**Git Context:**\n")
        sb.append("• Branch: ${gitContext["branch"]}\n")
        sb.append("• Status: ${gitContext["status"]}\n")
    }

    return sb.toString()
}
