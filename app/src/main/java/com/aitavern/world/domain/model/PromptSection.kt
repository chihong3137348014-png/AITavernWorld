package com.aitavern.world.domain.model

data class PromptSection(
    val id: String,
    val role: PromptRole,
    val content: String,
    val priority: Int,
    val tokenCount: Int,
    val source: PromptSource,
    val isRequired: Boolean = false,
    val messageName: String? = null,
    val speakerName: String? = null
)

@kotlinx.serialization.Serializable
enum class PromptRole { SYSTEM, USER, ASSISTANT }

enum class PromptSource {
    SYSTEM_PROMPT, CHARACTER_PROMPT, WORLD_RULES, WORLDBOOK,
    MEMORY, WORLD_STATE, MODULE, CHAT_HISTORY, AUTHORS_NOTE,
    USER_MESSAGE, EVENT_CONTEXT, VARIABLE_CONTEXT, MULTI_CHARACTER, GALLERY
}

data class AssembledPrompt(
    val sections: List<PromptSection>,
    val totalTokens: Int,
    val budgetUsed: Map<PromptSource, Int>,
    val truncated: List<PromptSource> = emptyList(),
    val macroVariables: Map<String, String>? = null,
    val macroWarnings: List<MacroProblem> = emptyList(),
    val firstHistoryMessageId: String? = null
) {
    fun toMessages(): List<PromptMessage> =
        sections.map { PromptMessage(it.role, it.content, it.messageName, it.speakerName) }
}

data class PromptMessage(val role: PromptRole, val content: String, val name: String? = null,
                         val speakerName: String? = null) {
    /** Backends without message-name support retain the example speaker in text. */
    val namedContent: String get() = if (speakerName != null) "$speakerName: $content" else content
}
