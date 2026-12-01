package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class WorkshopDraft(val id: String = UUID.randomUUID().toString(), val kind: String,
    val idea: String = "", val name: String = "", val description: String = "", val rules: String = "",
    val opening: String = "", val personality: String = "", val scenario: String = "",
    val moduleType: String = "SHOP", val limitations: String = "", val savedId: String? = null,
    val profile: Map<String, String> = emptyMap(), val worldbookId: String? = null,
    val worldbookEntries: List<WorkshopWorldbookEntry> = emptyList(), val worldbookFeedback: String = "") {
    val hasContent: Boolean get() = this != WorkshopDraft(id = id, kind = kind)
    val canSave get() = if (kind == WORLDBOOK) worldbookSaveProblem == null
        else name.isNotBlank() && (kind == "CHARACTER" || description.isNotBlank())

    val worldbookSaveProblem: String? get() {
        if (name.isBlank() || name.trim().length > 100) return "请填写 100 字以内的世界书名称"
        if (worldbookEntries.size !in 1..MAX_WORLDBOOK_ENTRIES) return "请保留 1～${MAX_WORLDBOOK_ENTRIES} 条设定"
        worldbookEntries.forEachIndexed { index, entry ->
            entry.problem?.let { return "第 ${index + 1} 条：$it" }
        }
        return null
    }

    fun validate() {
        require(kind in KINDS) { "不支持的创作类型" }
        if (kind == WORLDBOOK) {
            worldbookSaveProblem?.let { throw IllegalArgumentException(it) }
            return
        }
        require(name.isNotBlank() && name.length <= 100) { "请填写100字以内的名称" }
        require(canSave) { "请补充正文" }
        require(listOf(idea, description, rules, opening, personality, scenario, limitations).all { it.length <= 24000 }) { "草稿单项内容超过24000字" }
        require(profile.values.all { it.length <= 24000 }) { "人物资料单项内容超过24000字" }
        if (kind == "MODULE") require(moduleType in MODULE_TYPES) { "这个功能类型还没有对应页面，请选择现有类型" }
    }
    companion object {
        const val WORLDBOOK = "WORLDBOOK"
        const val MAX_WORLDBOOK_ENTRIES = 12
        val KINDS = setOf("WORLD", "CHARACTER", "MODULE", WORLDBOOK)

        val MODULE_TYPES = linkedMapOf("SHOP" to "商店", "INVENTORY" to "背包", "PEOPLE_PANEL" to "人物探视",
            "TERRITORY" to "领地", "CRAFTING" to "制作", "ATLAS_PEOPLE" to "人物档案", "ATLAS_PLACES" to "地点志",
            "ATLAS_EVENTS" to "事件簿", "ATLAS_ABILITIES" to "能力图鉴", "ATLAS_FACTIONS" to "阵营志")
    }
}

@Serializable
data class WorkshopWorldbookEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val content: String = "",
    val keywordText: String = "",
    val alwaysActive: Boolean = false,
) {
    val keywords: List<String> get() = keywordText.split(',', '，', '、', '\n', '\r')
        .map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }

    val problem: String? get() = when {
        title.isBlank() || title.trim().length > 100 -> "请填写 100 字以内的条目名称"
        content.isBlank() || content.trim().length > 2000 -> "请填写 2000 字以内的正文"
        keywordText.length > 1000 -> "关键词内容过长"
        !alwaysActive && keywords.isEmpty() -> "请填写触发关键词，或开启始终生效"
        keywords.size > 12 || keywords.any { it.length > 80 || it.startsWith('/') } -> "请填写最多 12 个普通关键词，每个不超过 80 字"
        else -> null
    }
}
