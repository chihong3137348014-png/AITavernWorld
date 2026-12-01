package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

data class AIRequest(
    val messages: List<PromptMessage>,
    val providerId: String,
    val model: String,
    val temperature: Float = 0.9f,
    val topP: Float = 1.0f,
    val topK: Int? = null,
    val maxTokens: Int = 2048,
    val frequencyPenalty: Float = 0.0f,
    val presencePenalty: Float = 0.0f,
    val repetitionPenalty: Float? = null,
    val stopSequences: List<String> = emptyList(),
    val stream: Boolean = true
)

sealed class AIStreamEvent {
    data class ContentDelta(val text: String) : AIStreamEvent()
    data class ContentComplete(val fullText: String) : AIStreamEvent()
    data class Error(val message: String, val code: String? = null) : AIStreamEvent()
    data object StreamStart : AIStreamEvent()
    data object StreamEnd : AIStreamEvent()
}

data class AIResponse(
    val content: String,
    val finishReason: String?,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val totalTokens: Int?,
    val model: String?,
    val structuredEvents: List<ParsedAIEvent> = emptyList()
)

enum class GenerationStatus {
    IDLE, STREAMING, COMPLETED, CANCELLED, FAILED, PARTIAL
}

@Serializable
data class ParsedAIEvent(
    val type: String,
    val data: Map<String, JsonElement>
)
