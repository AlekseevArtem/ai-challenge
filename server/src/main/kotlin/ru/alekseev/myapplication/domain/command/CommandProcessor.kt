package ru.alekseev.myapplication.domain.command

import ru.alekseev.myapplication.core.common.logTag

/**
 * Processor for slash commands.
 * Routes commands to their handlers and manages command registry.
 */
class CommandProcessor(
    private val commands: List<Command>
) {
    private val logTag = "CommandProcessor"

    private val commandMap: Map<String, Command> by lazy {
        commands.associateBy { it.name.lowercase() }
    }

    /**
     * Process a message and execute if it's a command.
     *
     * @param message The user's message
     * @param context Command execution context
     * @return CommandResult, or NotACommand if message is not a command
     */
    suspend fun process(message: String, context: CommandContext): CommandResult {
        val trimmed = message.trim()

        // Check if it's a command (starts with /)
        if (!trimmed.startsWith("/")) {
            return CommandResult.NotACommand
        }

        // Extract command name and arguments
        val parts = trimmed.substring(1).split(" ", limit = 2)
        val commandName = parts[0].lowercase()
        val args = if (parts.size > 1) parts[1] else ""

        // Find and execute command
        val command = commandMap[commandName]
        if (command == null) {
            println("$logTag Unknown command: /$commandName")
            return CommandResult.Error("Unknown command: /$commandName")
        }

        println("$logTag Executing command: /$commandName with args: [$args]")

        return try {
            command.execute(args, context)
        } catch (e: Exception) {
            println("$logTag Error executing command /$commandName: ${e.message}")
            e.printStackTrace()
            CommandResult.Error("Command failed: ${e.message}")
        }
    }

    /**
     * Get all registered commands for help display.
     */
    fun getRegisteredCommands(): List<Command> = commands

    /**
     * Check if a message is a command.
     */
    fun isCommand(message: String): Boolean {
        return message.trim().startsWith("/")
    }
}
