package ru.alekseev.myapplication.service

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.alekseev.myapplication.data.dto.ClaudeTool
import ru.alekseev.myapplication.data.dto.MCPTool

/**
 * Common interface for MCP clients (stdio and HTTP)
 */
interface IMCPClient {
    val isConnected: Boolean
    suspend fun connect(): Any
    suspend fun listTools(): List<MCPTool>
    suspend fun callTool(toolName: String, arguments: kotlinx.serialization.json.JsonObject?): ru.alekseev.myapplication.data.dto.MCPCallToolResult
    suspend fun disconnect()
}

/**
 * Built-in tool handler interface.
 * Used for tools that don't require an external MCP server.
 */
interface BuiltInToolHandler {
    suspend fun callTool(arguments: kotlinx.serialization.json.JsonObject?): String
}

/**
 * Manager for multiple MCP clients.
 * Handles connecting to MCP servers, collecting tools, and routing tool calls.
 */
class MCPManager {
    private val clients = mutableMapOf<String, IMCPClient>()
    private val toolToClient = mutableMapOf<String, String>()
    private val builtInTools = mutableMapOf<String, BuiltInToolHandlerInfo>()
    private val mutex = Mutex()

    data class BuiltInToolHandlerInfo(
        val handler: BuiltInToolHandler,
        val toolDefinition: ToolDefinition,
        val serverName: String  // Virtual server name for UI display
    )

    /**
     * Register a stdio-based MCP client with a unique name
     */
    fun registerClient(name: String, client: MCPClient) {
        clients[name] = object : IMCPClient {
            override val isConnected: Boolean get() = client.isConnected
            override suspend fun connect() = client.connect()
            override suspend fun listTools() = client.listTools()
            override suspend fun callTool(toolName: String, arguments: kotlinx.serialization.json.JsonObject?) =
                client.callTool(toolName, arguments)
            override suspend fun disconnect() {
                client.disconnect()
            }
        }
    }

    /**
     * Register an HTTP-based MCP client with a unique name
     */
    fun registerHttpClient(name: String, client: MCPHttpClient) {
        clients[name] = object : IMCPClient {
            override val isConnected: Boolean get() = client.isConnected
            override suspend fun connect() = client.connect()
            override suspend fun listTools() = client.listTools()
            override suspend fun callTool(toolName: String, arguments: kotlinx.serialization.json.JsonObject?) =
                client.callTool(toolName, arguments)
            override suspend fun disconnect() = client.disconnect()
        }
    }

    /**
     * Register a built-in tool handler.
     * Built-in tools are handled locally without an external MCP server.
     *
     * @param toolName The name of the tool
     * @param handler The handler that executes the tool
     * @param toolDefinition The tool definition for Claude API
     * @param serverName Virtual server name for UI display (e.g., "builtin-rag")
     */
    fun registerBuiltInTool(
        toolName: String,
        handler: BuiltInToolHandler,
        toolDefinition: ToolDefinition,
        serverName: String = "builtin"
    ) {
        builtInTools[toolName] = BuiltInToolHandlerInfo(
            handler = handler,
            toolDefinition = toolDefinition,
            serverName = serverName
        )
    }

    /**
     * Connect to all registered MCP clients
     */
    suspend fun connectAll() {
        mutex.withLock {
            clients.values.forEach { client ->
                try {
                    client.connect()
                    System.err.println("Successfully connected to MCP client: $client")
                } catch (e: Exception) {
                    System.err.println("Failed to connect to MCP client $client: ${e.message}")
                    e.printStackTrace()
                }
            }
        }
    }

    /**
     * Get all available tools from all connected MCP clients and built-in tools
     */
    suspend fun getAllTools(): List<ClaudeTool> {
        val allTools = mutableListOf<ClaudeTool>()

        // Add built-in tools first
        builtInTools.forEach { (toolName, toolInfo) ->
            allTools.add(
                ClaudeTool(
                    name = toolName,
                    description = toolInfo.toolDefinition.description,
                    inputSchema = toolInfo.toolDefinition.inputSchema
                )
            )
        }

        // Add MCP tools from connected clients
        clients.forEach { (clientName, client) ->
            if (client.isConnected) {
                try {
                    val mcpTools = client.listTools()
                    mcpTools.forEach { mcpTool ->
                        // Map tool to client for routing
                        toolToClient[mcpTool.name] = clientName

                        // Convert MCPTool to ClaudeTool
                        allTools.add(
                            ClaudeTool(
                                name = mcpTool.name,
                                description = mcpTool.description,
                                inputSchema = mcpTool.inputSchema
                            )
                        )
                    }
                } catch (e: Exception) {
                    System.err.println("Failed to list tools from MCP client $clientName: ${e.message}")
                    e.printStackTrace()
                }
            }
        }

        return allTools
    }

    /**
     * Call a tool by routing to the appropriate MCP client or built-in handler
     */
    suspend fun callTool(toolName: String, arguments: kotlinx.serialization.json.JsonObject?): String {
        // Check if it's a built-in tool first
        val builtInTool = builtInTools[toolName]
        if (builtInTool != null) {
            return builtInTool.handler.callTool(arguments)
        }

        // Otherwise route to MCP client
        val clientName = toolToClient[toolName]
            ?: throw IllegalArgumentException("Unknown tool: $toolName")

        val client = clients[clientName]
            ?: throw IllegalStateException("MCP client not found: $clientName")

        if (!client.isConnected) {
            throw IllegalStateException("MCP client is not connected: $clientName")
        }

        val result = client.callTool(toolName, arguments)

        if (result.isError) {
            throw Exception("Tool call failed: ${result.content.firstOrNull()?.text ?: "Unknown error"}")
        }

        return result.content.firstOrNull()?.text ?: ""
    }

    /**
     * Disconnect all MCP clients
     */
    suspend fun disconnectAll() {
        mutex.withLock {
            clients.values.forEach { client ->
                try {
                    client.disconnect()
                } catch (e: Exception) {
                    System.err.println("Error disconnecting MCP client: ${e.message}")
                }
            }
            toolToClient.clear()
        }
    }

    /**
     * Get information about registered clients
     */
    fun getClientsInfo(): Map<String, Boolean> {
        return clients.mapValues { (_, client) -> client.isConnected }
    }

    /**
     * Get the MCP server name (or virtual server name for built-in tools) for a given tool.
     * Returns null if the tool is not found.
     *
     * @param toolName The name of the tool
     * @return The server name (e.g., "devops", "builtin-rag") or null if not found
     */
    fun getServerForTool(toolName: String): String? {
        // Check built-in tools first
        val builtInTool = builtInTools[toolName]
        if (builtInTool != null) {
            return builtInTool.serverName
        }

        // Check MCP tools
        return toolToClient[toolName]
    }
}
