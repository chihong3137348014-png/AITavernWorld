package com.aitavern.world.domain.model

data class ChatMessage(
    val id: String,
    val worldId: String,
    val branchId: String,
    val parentMessageId: String?,
    val role: MessageRole,
    val characterId: String?,
    val characterName: String?,
    val content: String,
    val metadata: MessageMetadata?,
    val isDeleted: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

enum class MessageRole { USER, ASSISTANT, SYSTEM, EVENT }

data class MessageMetadata(
    val generationStatus: GenerationStatus = GenerationStatus.COMPLETED,
    val model: String? = null,
    val tokenCount: Int? = null,
    val structuredEvents: List<ParsedAIEvent> = emptyList(),
    val isEdited: Boolean = false,
    val editHistory: List<String> = emptyList()
)

data class ChatBranch(
    val id: String,
    val worldId: String,
    val parentBranchId: String?,
    val branchFromMessageId: String?,
    val name: String,
    val isActive: Boolean,
    val createdAt: Long
)

data class ChatParticipants(
    val worldId: String,
    val branchId: String,
    val activeCharacterIds: List<String>,
    val activeNpcIds: List<String>,
    val temporaryCharacters: List<String> = emptyList()
)
