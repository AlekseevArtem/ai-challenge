package ru.alekseev.myapplication.feature.main.domain.entity

import kotlinx.serialization.Serializable

/**
 * Domain model for RAG usage statistics.
 * Provides context about retrieval and filtering applied.
 */
@Serializable
data class RagStatistics(
    val enabled: Boolean,
    val retrievedChunks: Int,
    val filtersApplied: Boolean,
    val filterThreshold: Double? = null
)
