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

@kotlinx.serialization.Serializable
enum class PromptSource(val label: String) {
    SYSTEM("核心系统指令"),
    SYSTEM_PROMPT("预设主提示词"),
    PRESET("其他预设提示词"),
    CHARACTER_PROMPT("人物设定"),
    WORLD_RULES("世界设定和规则"),
    WORLDBOOK("世界书"),
    MEMORY("长期记忆"),
    WORLD_STATE("剧情记忆和世界状态"),
    MODULE("扩展模块"),
    CHAT_HISTORY("聊天历史及开场白"),
    AUTHORS_NOTE("作者注释"),
    USER_MESSAGE("当前输入"),
    EVENT_CONTEXT("事件"),
    VARIABLE_CONTEXT("变量"),
    MULTI_CHARACTER("多人设定"),
    GALLERY("图库目录"),
}

@kotlinx.serialization.Serializable
data class PromptSourceBudget(
    val source: PromptSource,
    val requestedTokens: Int,
    val retainedTokens: Int,
    val limitTokens: Int? = null,
)

@kotlinx.serialization.Serializable
data class PromptBudgetReport(
    val availableBudget: Int,
    val requiredTokens: Int,
    val sources: List<PromptSourceBudget>,
) {
    val requestedTokens: Int get() = sources.sumOf { it.requestedTokens }
    val retainedTokens: Int get() = sources.sumOf { it.retainedTokens }
    val wasTrimmed: Boolean get() = sources.any { it.requestedTokens > it.retainedTokens }
}

class PromptBudgetExceeded(val report: PromptBudgetReport) : IllegalArgumentException(
    "当前输入超过预设上下文预算，请缩短输入或增加上下文长度"
)

data class AssembledPrompt(
    val sections: List<PromptSection>,
    val totalTokens: Int,
    val budgetUsed: Map<PromptSource, Int>,
    val truncated: List<PromptSource> = emptyList(),
    val macroVariables: Map<String, String>? = null,
    val macroWarnings: List<MacroProblem> = emptyList(),
    val firstHistoryMessageId: String? = null,
    val budget: PromptBudgetReport,
) {
    fun toMessages(): List<PromptMessage> =
        sections.map { PromptMessage(it.role, it.content, it.messageName, it.speakerName) }
}

data class PromptMessage(val role: PromptRole, val content: String, val name: String? = null,
                         val speakerName: String? = null) {
    /** Backends without message-name support retain the example speaker in text. */
    val namedContent: String get() = if (speakerName != null) "$speakerName: $content" else content
}
