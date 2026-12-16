package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.domain.model.StoryUpdate
import com.aitavern.world.domain.model.RelationshipChange
import kotlinx.serialization.json.*

data class StoryOutput(val text: String, val update: StoryUpdate?, val notice: String?,
    val relationshipNotice: String? = null) {
    companion object {
        const val OPEN = "[[WORLD_UPDATE]]"
        const val CLOSE = "[[/WORLD_UPDATE]]"
        private val json = Json { ignoreUnknownKeys = false }
        private val completeBlocks = Regex("\\[\\[WORLD_UPDATE\\]\\].*?\\[\\[/WORLD_UPDATE\\]\\]", RegexOption.DOT_MATCHES_ALL)
        private fun finalText(raw: String): String {
            val withoutBlocks = completeBlocks.replace(raw, "")
            return if (withoutBlocks.contains(OPEN)) visible(withoutBlocks) else withoutBlocks.trimEnd()
        }
        fun visible(raw: String): String {
            val start = raw.indexOf(OPEN)
            if (start >= 0) return raw.substring(0, start).trimEnd()
            // Hold a partially streamed marker instead of flashing its JSON into the reader.
            for (size in minOf(raw.length, OPEN.length - 1) downTo 1)
                if (raw.endsWith(OPEN.take(size))) return raw.dropLast(size).trimEnd()
            return raw
        }
        fun parse(raw: String): StoryOutput {
            val visible = finalText(raw)
            val start = raw.indexOf(OPEN)
            if (start < 0) {
                val incomplete = (7 until OPEN.length).any { raw.endsWith(OPEN.take(it)) }
                return StoryOutput(if (incomplete) visible(raw) else raw, null,
                    if (incomplete) "剧情变化记录不完整，人物、事实与物品记录未更新；可能是回复额度不足。"
                    else "AI 未提供本轮剧情变化，故事已保存，人物、事实与物品记录未更新。")
            }
            val end = raw.indexOf(CLOSE, start + OPEN.length)
            if (end < 0) return StoryOutput(visible, null, "剧情变化记录不完整，人物、事实与物品记录未更新；可能是回复额度不足。")
            if (raw.indexOf(OPEN, start + OPEN.length) >= 0 || raw.substring(end + CLOSE.length).isNotBlank())
                return StoryOutput(visible, null, "一轮只能有一份末尾剧情变化记录，人物、事实与物品记录未更新。")
            return try {
                val payload = raw.substring(start + OPEN.length, end).trim()
                require(payload.length <= 32000) { "剧情变化记录超过大小限制" }
                val fields = json.parseToJsonElement(payload).jsonObject
                // An invalid relationship must not discard a valid quest, item or character.
                val base = json.decodeFromJsonElement<StoryUpdate>(JsonObject(fields - "relationships" - "relationshipRule"))
                val rawRelationships = fields["relationships"]
                val rows = rawRelationships as? JsonArray
                var bad = "relationshipRule" in fields || rawRelationships != null && (rows == null || rows.size > 24)
                val changes = rows?.takeIf { it.size <= 24 }.orEmpty().mapNotNull { element ->
                    try {
                        val row = element.jsonObject
                        require(listOf("personKey", "metric", "eventId").all { row.getValue(it).jsonPrimitive.isString })
                        require(listOf("before", "after").all { !row.getValue(it).jsonPrimitive.isString && row.getValue(it).jsonPrimitive.intOrNull != null })
                        require(row["reason"]?.jsonPrimitive?.isString != false)
                        json.decodeFromJsonElement<RelationshipChange>(element)
                    } catch (_: Exception) { bad = true; null }
                }
                val update = base.copy(relationships = changes)
                require(update.npcs.all { it.details.isEmpty() }) { "自定义人物条目由用户在人物档案中保存" }
                StoryOutput(visible, update, null, if (bad) "格式不符的关系记录或非本人设置已略过。" else null)
            } catch (e: Exception) { StoryOutput(visible, null, "剧情变化格式无效，人物、事实与物品记录未更新：${e.message?.take(180)}") }
        }
    }
}
