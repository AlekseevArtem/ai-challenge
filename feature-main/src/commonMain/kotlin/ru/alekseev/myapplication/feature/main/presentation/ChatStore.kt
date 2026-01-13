@file:OptIn(ExperimentalUuidApi::class, ExperimentalTime::class)

package ru.alekseev.myapplication.feature.main.presentation

import ru.alekseev.myapplication.feature.main.domain.entity.AlertEntity
import ru.alekseev.myapplication.feature.main.domain.entity.ChatMessage
import ru.alekseev.myapplication.feature.main.domain.entity.ChatMessageState
import ru.alekseev.myapplication.feature.main.domain.entity.CommandInfo
import ru.alekseev.myapplication.feature.main.domain.usecase.ConnectToChatUseCase
import ru.alekseev.myapplication.feature.main.domain.usecase.ObserveMessagesUseCase
import ru.alekseev.myapplication.feature.main.domain.usecase.SendMessageUseCase
import ru.alekseev.myapplication.domain.entity.RagMode
import ru.alekseev.myapplication.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import pro.respawn.flowmvi.api.Container
import pro.respawn.flowmvi.api.MVIAction
import pro.respawn.flowmvi.api.MVIIntent
import pro.respawn.flowmvi.api.MVIState
import pro.respawn.flowmvi.api.Store
import pro.respawn.flowmvi.dsl.store
import pro.respawn.flowmvi.plugins.init
import pro.respawn.flowmvi.plugins.recover
import pro.respawn.flowmvi.plugins.reduce
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class ChatState(
    val messages: List<ChatMessage> = emptyList(),
    val currentMessage: String = "",
    val error: String? = null,
    val isLoading: Boolean = false,
    val ragMode: RagMode = RagMode.Disabled,
    val availableCommands: List<CommandInfo> = emptyList()
) : MVIState

sealed interface ChatIntent : MVIIntent {
    data class SendMessage(val message: String) : ChatIntent
    data class UpdateMessageText(val text: String) : ChatIntent
    data object ClearError : ChatIntent
    data object Connect : ChatIntent
}

sealed interface ChatAction : MVIAction {
    data class ShowError(val message: String) : ChatAction
    data class ShowAlert(val alert: AlertEntity) : ChatAction
}

class ChatStore(
    private val sendMessageUseCase: SendMessageUseCase,
    private val observeMessagesUseCase: ObserveMessagesUseCase,
    private val connectToChatUseCase: ConnectToChatUseCase,
    private val settingsRepository: SettingsRepository,
) : Container<ChatState, ChatIntent, ChatAction> {

    override val store: Store<ChatState, ChatIntent, ChatAction> = store(ChatState()) {
        configure {
            debuggable = true
            parallelIntents = true

            this@store.recover { exception ->
                updateState { copy(error = exception.message) }
                null
            }
        }

        init {
            // Connect to chat on start
            connectToChatUseCase()

            // Observe settings to track RAG mode
            settingsRepository.observeSettings().onEach { settings ->
                updateState {
                    copy(ragMode = settings.ragMode)
                }
            }.launchIn(CoroutineScope(coroutineContext))

            // Observe messages
            observeMessagesUseCase().onEach { result ->
                result.onSuccess { messageState ->
                    updateState {
                        when (messageState) {
                            is ChatMessageState.Loading -> {
                                copy(
                                    isLoading = true,
                                )
                            }
                            is ChatMessageState.Data -> {
                                copy(
                                    messages = messages + messageState.message,
                                    isLoading = false
                                )
                            }
                            is ChatMessageState.History -> {
                                copy(
                                    messages = messageState.messages
                                )
                            }
                            is ChatMessageState.Alert -> {
                                action(ChatAction.ShowAlert(messageState.alert))
                                this
                            }
                            is ChatMessageState.Cleared -> {
                                // Messages were cleared, show success notification
                                action(ChatAction.ShowAlert(
                                    AlertEntity(
                                        id = Uuid.random().toString(),
                                        title = "Success",
                                        message = "Chat history cleared successfully",
                                        severity = ru.alekseev.myapplication.feature.main.domain.entity.AlertSeverity.SUCCESS,
                                        timestamp = Clock.System.now().toEpochMilliseconds()
                                    )
                                ))
                                copy(
                                    messages = emptyList(),
                                    isLoading = false
                                )
                            }
                            is ChatMessageState.Commands -> {
                                // Store available commands for autocomplete
                                println("[ChatStore] Received Commands: ${messageState.commands.map { it.name }}")
                                copy(
                                    availableCommands = messageState.commands
                                )
                            }
                        }
                    }
                }.onFailure { error ->
                    updateState {
                        copy(
                            error = error.message
                        )
                    }
                    action(ChatAction.ShowError(error.message ?: "Unknown error"))
                }
            }.launchIn(CoroutineScope(coroutineContext))
        }

        reduce { intent ->
            when (intent) {
                is ChatIntent.UpdateMessageText -> updateState {
                    copy(currentMessage = intent.text, error = null)
                }

                is ChatIntent.SendMessage -> {
                    val messageText = intent.message.trim()
                    if (messageText.isEmpty()) return@reduce

                    // Don't add slash commands to the message list
                    // They will be processed by the backend and won't generate regular message responses
                    val isCommand = messageText.startsWith("/")
                    if (isCommand) {
                        // Just send the command to server, don't add to local message list
                        var currentRagMode: RagMode = RagMode.Disabled
                        updateState {
                            currentRagMode = ragMode
                            copy(
                                currentMessage = "",
                                error = null
                            )
                        }
                        sendMessageUseCase(messageText, currentRagMode)
                        return@reduce
                    }

                    // Add user message immediately (only for non-commands)
                    val userMessage = ChatMessage(
                        id = Uuid.random().toString(),
                        content = messageText,
                        isFromUser = true,
                        timestamp = Clock.System.now().toEpochMilliseconds(),
                    )

                    // Capture current RAG mode from state
                    var currentRagMode: RagMode = RagMode.Disabled
                    updateState {
                        currentRagMode = ragMode
                        copy(
                            messages = messages,
                            currentMessage = "",
                            error = null
                        )
                    }

                    // Send message to server with current RAG mode
                    sendMessageUseCase(messageText, currentRagMode)
                }

                is ChatIntent.ClearError -> updateState {
                    copy(error = null)
                }

                is ChatIntent.Connect -> {
                    connectToChatUseCase()
                }
            }
        }
    }
}