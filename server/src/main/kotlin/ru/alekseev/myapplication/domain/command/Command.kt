package ru.alekseev.myapplication.domain.command

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Result of executing a command.
 * Can be sent directly to the client via WebSocket.
 */
sealed class CommandResult {
    /**
     * Command executed successfully, response should be sent to client.
     * @param responseDto The DTO to send (e.g., ChatResponseDto.Cleared, ChatResponseDto.Data)
     */
    data class Success(
        val responseType: ResponseType,
        val data: Map<String, Any?> = emptyMap()
    ) : CommandResult()

    /**
     * Command failed with an error.
     */
    data class Error(val message: String) : CommandResult()

    /**
     * Command not recognized (should fall through to normal message processing).
     */
    data object NotACommand : CommandResult()
}

/**
 * Response types for command results.
 * Maps to ChatResponseDto types.
 */
enum class ResponseType {
    CLEARED,     // ChatResponseDto.Cleared
    HELP,        // Special help response
    DATA,        // ChatResponseDto.Data
    ERROR        // ChatResponseDto.Error
}

/**
 * Interface for slash commands.
 * All commands must implement this interface.
 */
interface Command {
    /**
     * The command name (without slash), e.g., "clear", "help"
     */
    val name: String

    /**
     * Short description of what the command does.
     */
    val description: String

    /**
     * Execute the command.
     *
     * @param args Command arguments (everything after the command name)
     * @param context Execution context (user id, etc.)
     * @return CommandResult
     */
    suspend fun execute(args: String, context: CommandContext): CommandResult
}

/**
 * Execution context for commands.
 */
data class CommandContext(
    val userId: String,
    val metadata: Map<String, Any?> = emptyMap()
)
