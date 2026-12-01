package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.domain.model.StoryUpdate
import kotlinx.serialization.json.Json

data class StoryOutput(val text: String, val update: StoryUpdate?, val notice: String?) {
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
                val update = json.decodeFromString<StoryUpdate>(payload)
                require(update.npcs.all { it.details.isEmpty() }) { "自定义人物条目由用户在人物档案中保存" }
                StoryOutput(visible, update, null)
            } catch (e: Exception) { StoryOutput(visible, null, "剧情变化格式无效，人物、事实与物品记录未更新：${e.message?.take(180)}") }
        }
    }
}
