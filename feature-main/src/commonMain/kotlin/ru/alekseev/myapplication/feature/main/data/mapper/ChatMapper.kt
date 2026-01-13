package ru.alekseev.myapplication.feature.main.data.mapper

import ru.alekseev.myapplication.feature.main.domain.entity.AlertEntity
import ru.alekseev.myapplication.feature.main.domain.entity.AlertSeverity
import ru.alekseev.myapplication.feature.main.domain.entity.ChatMessage
import ru.alekseev.myapplication.feature.main.domain.entity.MessageInfo
import ru.alekseev.myapplication.feature.main.domain.entity.RagChunkInfo
import ru.alekseev.myapplication.feature.main.domain.entity.RagStatistics
import ru.alekseev.myapplication.feature.main.domain.entity.ToolCallInfo
import ru.alekseev.myapplication.data.dto.AlertSeverityDto
import ru.alekseev.myapplication.data.dto.ChatMessageDto
import ru.alekseev.myapplication.data.dto.MessageInfoDto
import ru.alekseev.myapplication.data.dto.MessageSender
import ru.alekseev.myapplication.data.dto.RagChunkInfoDto
import ru.alekseev.myapplication.data.dto.RagStatisticsDto
import ru.alekseev.myapplication.data.dto.ToolCallInfoDto
import ru.alekseev.myapplication.data.dto.UserAlertDto
import ru.alekseev.myapplication.data.dto.CommandInfoDto
import ru.alekseev.myapplication.feature.main.domain.entity.CommandInfo

// MessageInfo mappers
fun MessageInfoDto.toDomain(): MessageInfo {
    return MessageInfo(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        responseTimeMs = responseTimeMs,
        model = model,
        cost = cost,
        ragChunks = ragChunks?.map { it.toDomain() },
        toolCalls = toolCalls?.map { it.toDomain() },
        ragStatistics = ragStatistics?.toDomain()
    )
}

fun MessageInfo.toDto(): MessageInfoDto {
    return MessageInfoDto(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        responseTimeMs = responseTimeMs,
        model = model,
        cost = cost,
        ragChunks = ragChunks?.map { it.toDto() },
        toolCalls = toolCalls?.map { it.toDto() },
        ragStatistics = ragStatistics?.toDto()
    )
}

// Provenance mappers
fun RagChunkInfoDto.toDomain(): RagChunkInfo {
    return RagChunkInfo(
        filePath = filePath,
        fileName = fileName,
        similarity = similarity,
        chunkPreview = chunkPreview,
        startToken = startToken,
        endToken = endToken
    )
}

fun RagChunkInfo.toDto(): RagChunkInfoDto {
    return RagChunkInfoDto(
        filePath = filePath,
        fileName = fileName,
        similarity = similarity,
        chunkPreview = chunkPreview,
        startToken = startToken,
        endToken = endToken
    )
}

fun ToolCallInfoDto.toDomain(): ToolCallInfo {
    return ToolCallInfo(
        toolName = toolName,
        mcpServer = mcpServer,
        input = input,
        timestamp = timestamp
    )
}

fun ToolCallInfo.toDto(): ToolCallInfoDto {
    return ToolCallInfoDto(
        toolName = toolName,
        mcpServer = mcpServer,
        input = input,
        timestamp = timestamp
    )
}

fun RagStatisticsDto.toDomain(): RagStatistics {
    return RagStatistics(
        enabled = enabled,
        retrievedChunks = retrievedChunks,
        filtersApplied = filtersApplied,
        filterThreshold = filterThreshold
    )
}

fun RagStatistics.toDto(): RagStatisticsDto {
    return RagStatisticsDto(
        enabled = enabled,
        retrievedChunks = retrievedChunks,
        filtersApplied = filtersApplied,
        filterThreshold = filterThreshold
    )
}

// ChatMessage mappers
fun ChatMessageDto.toDomain(): ChatMessage {
    return ChatMessage(
        id = id,
        content = content,
        isFromUser = sender == MessageSender.USER,
        timestamp = timestamp,
        messageInfo = messageInfo?.toDomain(),
        usedRag = usedRag
    )
}

fun ChatMessage.toDto(): ChatMessageDto {
    return ChatMessageDto(
        id = id,
        content = content,
        sender = if (isFromUser) MessageSender.USER else MessageSender.ASSISTANT,
        timestamp = timestamp,
        messageInfo = messageInfo?.toDto(),
        usedRag = usedRag
    )
}

fun UserAlertDto.toDomain(): AlertEntity {
    return AlertEntity(
        id = id,
        title = title,
        message = message,
        severity = when (severity) {
            AlertSeverityDto.INFO -> AlertSeverity.INFO
            AlertSeverityDto.WARNING -> AlertSeverity.WARNING
            AlertSeverityDto.ERROR -> AlertSeverity.ERROR
            AlertSeverityDto.SUCCESS -> AlertSeverity.SUCCESS
        },
        timestamp = timestamp,
        category = category,
        actionLabel = actionLabel,
        actionData = actionData
    )
}

fun AlertEntity.toDto(): UserAlertDto {
    return UserAlertDto(
        id = id,
        title = title,
        message = message,
        severity = when (severity) {
            AlertSeverity.INFO -> AlertSeverityDto.INFO
            AlertSeverity.WARNING -> AlertSeverityDto.WARNING
            AlertSeverity.ERROR -> AlertSeverityDto.ERROR
            AlertSeverity.SUCCESS -> AlertSeverityDto.SUCCESS
        },
        timestamp = timestamp,
        category = category,
        actionLabel = actionLabel,
        actionData = actionData
    )
}

fun CommandInfoDto.toDomain(): CommandInfo {
    return CommandInfo(
        name = name,
        description = description,
        usage = usage
    )
}

// Explicit function name to avoid import ambiguity
fun CommandInfoDto.toCommandDomain(): CommandInfo {
    println("[ChatMapper] toCommandDomain called: name=$name, description=$description, usage=$usage")
    return toDomain()
}
