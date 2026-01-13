package ru.alekseev.myapplication.feature.main.data.repository

import ru.alekseev.myapplication.feature.main.data.mapper.toDomain
import ru.alekseev.myapplication.feature.main.domain.entity.ChatMessageState
import ru.alekseev.myapplication.feature.main.domain.repository.ChatConnectionRepository
import ru.alekseev.myapplication.feature.main.domain.usecase.DispatchAlertUseCase
import ru.alekseev.myapplication.domain.entity.RagMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.alekseev.myapplication.data.datasource.ChatWebSocketDataSource
import ru.alekseev.myapplication.data.dto.ChatResponseDto
import ru.alekseev.myapplication.data.dto.CommandInfoDto
import ru.alekseev.myapplication.feature.main.data.mapper.toCommandDomain

class ChatConnectionRepositoryImpl(
    private val webSocketDataSource: ChatWebSocketDataSource,
    private val dispatchAlertUseCase: DispatchAlertUseCase,
) : ChatConnectionRepository {

    override suspend fun sendMessage(message: String, ragMode: RagMode) {
        webSocketDataSource.sendMessage(message, ragMode)
    }

    override fun observeMessages(): Flow<Result<ChatMessageState>> {
        return webSocketDataSource.observeMessages().map { response ->
            println("[ChatConnectionRepositoryImpl] Received response: ${response::class.simpleName}")
            when (response) {
                is ChatResponseDto.Error -> Result.failure(Exception(response.error))
                is ChatResponseDto.Data -> Result.success(
                    ChatMessageState.Data(response.message.toDomain())
                )

                is ChatResponseDto.Loading -> Result.success(ChatMessageState.Loading)
                is ChatResponseDto.History -> Result.success(
                    ChatMessageState.History(response.messages.map { it.toDomain() })
                )

                is ChatResponseDto.Alert -> {
                    val domainAlert = response.alert.toDomain()
                    dispatchAlertUseCase(domainAlert)
                    Result.success(ChatMessageState.Alert(domainAlert))
                }

                is ChatResponseDto.Cleared -> Result.success(ChatMessageState.Cleared)
                is ChatResponseDto.Commands -> {
                    println("[ChatConnectionRepositoryImpl] Processing Commands: ${response.commands.size} commands")
                    val domainCommands = response.commands.map { it.toCommandDomain() }
                    println("[ChatConnectionRepositoryImpl] Mapped to domain: ${domainCommands.map { it.name }}")
                    Result.success(ChatMessageState.Commands(domainCommands))
                }
            }
        }
    }

    override suspend fun connect() {
        webSocketDataSource.connect()
    }

    override suspend fun disconnect() {
        webSocketDataSource.disconnect()
    }
}