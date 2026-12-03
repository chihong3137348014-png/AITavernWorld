package com.aitavern.world.domain.model

/**
 * Complete runtime context for a world.
 * Ensures AI context isolation - no cross-world data leakage.
 */
data class WorldContext(
    val worldId: String,
    val chatId: String,
    val branchId: String,
    val characterIds: List<String>,
    val worldRules: String,
    val worldState: Map<String, Any>,
    val activeWorldbookEntries: List<WorldbookMatch>,
    val memories: List<MemorySummary>,
    val variables: Map<String, VariableValue>,
    val moduleContributions: List<ModulePromptContribution>,
    val recentEvents: List<EventSummary>,
    val participants: ChatParticipants,
    val conversationSettings: ConversationSettings = ConversationSettings(),
    val worldName: String = "",
    val worldDescription: String = "",
    val narrativeEnabled: Boolean = false,
    val storyMemory: String = "",
    val macroVariables: Map<String, String> = emptyMap(),
    val worldbookBudgetOmittedTokens: Int = 0,
)

data class WorldbookMatch(
    val entryId: String, val name: String, val content: String,
    val priority: Int, val insertionPosition: String, val tokenCount: Int,
    val depth: Int = 4, val role: Int = 0, val macrosExpanded: Boolean = false,
    val outletName: String? = null
)

data class MemorySummary(
    val id: String, val memoryType: String, val content: String,
    val importance: Int, val tokenCount: Int
)

data class VariableValue(val name: String, val value: Any, val valueType: String)

data class ModulePromptContribution(
    val moduleId: String, val moduleName: String,
    val content: String, val priority: Int, val tokenCount: Int
)

data class EventSummary(
    val id: String, val eventType: String,
    val displayText: String, val timestamp: Long
)
