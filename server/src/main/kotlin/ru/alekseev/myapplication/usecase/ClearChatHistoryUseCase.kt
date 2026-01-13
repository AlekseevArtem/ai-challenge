package ru.alekseev.myapplication.usecase

import ru.alekseev.myapplication.domain.model.UserId
import ru.alekseev.myapplication.repository.ChatRepository

/**
 * Use case for clearing all chat history (messages and summaries) for a user.
 * Used by the /clear command.
 */
class ClearChatHistoryUseCase(
    private val chatRepository: ChatRepository
) {
    /**
     * Clears all messages and summaries for the given user.
     *
     * @param userId The user identifier (defaults to DEFAULT_USER_ID)
     * @return true if successful, false otherwise
     */
    suspend operator fun invoke(userId: UserId = UserId.DEFAULT): Boolean {
        return try {
            chatRepository.clearAllHistory(userId)
            true
        } catch (e: Exception) {
            println("Error clearing chat history: ${e.message}")
            e.printStackTrace()
            false
        }
    }
}
