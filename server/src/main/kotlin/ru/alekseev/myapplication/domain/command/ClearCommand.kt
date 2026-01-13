package ru.alekseev.myapplication.domain.command

import ru.alekseev.myapplication.repository.ChatRepository

/**
 * Command to clear all chat history (messages and summaries).
 */
class ClearCommand(
    private val chatRepository: ChatRepository
) : Command {
    override val name: String = "clear"
    override val description: String = "Clear all chat history"

    override suspend fun execute(args: String, context: CommandContext): CommandResult {
        return try {
            chatRepository.clearAllHistory(ru.alekseev.myapplication.domain.model.UserId(context.userId))
            CommandResult.Success(ResponseType.CLEARED)
        } catch (e: Exception) {
            CommandResult.Error("Failed to clear history: ${e.message}")
        }
    }
}
