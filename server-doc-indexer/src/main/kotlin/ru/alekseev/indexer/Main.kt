package ru.alekseev.indexer

import kotlinx.coroutines.runBlocking
import ru.alekseev.indexer.data.ollama.OllamaClient
import ru.alekseev.indexer.domain.pipeline.IndexingPipeline
import ru.alekseev.myapplication.core.common.OllamaDefaults
import ru.alekseev.myapplication.core.common.RAGDefaults

/**
 * Main entry point for the document indexing application.
 *
 * Usage:
 *   ./gradlew :server-doc-indexer:run
 */
fun main(args: Array<String>) {
    val ollamaUrl = args.getOrNull(0) ?: OllamaDefaults.DEFAULT_BASE_URL
    val outputDir = args.getOrNull(1) ?: RAGDefaults.DEFAULT_INDEX_DIR

    val currentDir = System.getProperty("user.dir")

    println("Document Indexing Pipeline")
    println("===========================")
    println("Working Directory: $currentDir")
    println("Ollama Server: $ollamaUrl")
    println("Output Directory: $outputDir")
    println()

    val ollamaClient = OllamaClient(ollamaUrl, OllamaDefaults.EMBEDDING_MODEL)

    try {
        runBlocking {
            // Test Ollama connection first
            println("Testing connections...")
            try {
                ollamaClient.embed("test")
                println("✓ Ollama server is reachable")
            } catch (e: Exception) {
                println("✗ Ollama server is not reachable: ${e.message}")
                println("  Please ensure Ollama is running and the model is pulled:")
                println("  ollama pull ${OllamaDefaults.EMBEDDING_MODEL}")
                return@runBlocking
            }

            println()

            // Run the indexing pipeline
            val pipeline = IndexingPipeline(
                ollamaClient = ollamaClient,
                outputDir = outputDir,
                chunkSize = 1024,
                overlapSize = 100
            )

            pipeline.run()
        }
    } finally {
        ollamaClient.close()
    }

    println("\nDone!")
}
