package ru.alekseev.mcp.devops

fun main(args: Array<String>) {
    val port = args.firstOrNull()?.toIntOrNull() ?: 8082

    System.err.println("DevOps MCP Server starting on port $port...")

    val toolProviders = listOf(
        DevOpsToolProvider(),
        // FilesystemToolProvider() - TEMPORARILY DISABLED
        // RAG (search_codebase tool) provides file content search functionality
        // Filesystem tools cause token limit issues with recursive directory listings
    )

    val server = MCPServer(toolProviders)
    val httpServer = MCPHttpServer(server, port)

    System.err.println("DevOps MCP Server running on http://localhost:$port/mcp")
    System.err.println("Available tools: docker_ps, build_android_app, start_emulator, deploy_to_emulator, git_status, git_diff, git_branch, git_log")
    System.err.println("NOTE: Filesystem tools (list_directory, read_file) temporarily disabled - use search_codebase RAG tool instead")
    System.err.println("Health check: http://localhost:$port/health")

    httpServer.start()
}
