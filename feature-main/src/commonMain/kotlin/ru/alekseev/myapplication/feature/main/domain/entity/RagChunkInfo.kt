package ru.alekseev.myapplication.feature.main.domain.entity

import kotlinx.serialization.Serializable

/**
 * Domain model for RAG chunk information.
 * Contains provenance data about a specific chunk used in the response.
 */
@Serializable
data class RagChunkInfo(
    val filePath: String,
    val fileName: String,
    val similarity: Double,
    val chunkPreview: String,
    val startToken: Int,
    val endToken: Int
)
