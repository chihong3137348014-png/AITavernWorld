package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ReplyHideRule(
    val id: String,
    val name: String,
    val start: String,
    val end: String,
    val enabled: Boolean = true,
    val ignoreCase: Boolean = true
) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 80) { "隐藏规则标识无效" }
        require(name.isNotBlank() && name.length <= 40) { "规则名称须为 1–40 个字" }
        require(start.isNotBlank() && end.isNotBlank() && start.length <= 80 && end.length <= 80) { "开始和结束标记须为 1–80 个字" }
        require(!start.equals(end, ignoreCase)) { "开始和结束标记不能相同" }
    }
}

@Serializable
data class ReplyDisplaySettings(val rules: List<ReplyHideRule> = emptyList()) {
    fun validate() {
        require(rules.size <= 12) { "最多保存 12 条隐藏规则" }
        require(rules.map { it.id }.distinct().size == rules.size) { "隐藏规则标识重复" }
        rules.forEach { it.validate() }
    }
}

data class ReplyDisplayResult(val text: String, val hiddenSections: Int, val unclosed: Boolean)

/** Display only. Never persist this result or feed it into prompt/state assembly.
 * Match only the literal boundaries the user configured.
 */
object ReplyDisplay {
    fun render(raw: String, settings: ReplyDisplaySettings, streaming: Boolean = false): ReplyDisplayResult {
        settings.validate()
        var text = raw
        var count = 0
        var unclosed = false
        for (rule in settings.rules.filter { it.enabled }) {
            val visible = StringBuilder()
            var offset = 0
            while (offset < text.length) {
                val start = text.indexOf(rule.start, offset, rule.ignoreCase)
                if (start < 0) { visible.append(text, offset, text.length); break }
                visible.append(text, offset, start)
                count++
                val end = text.indexOf(rule.end, start + rule.start.length, rule.ignoreCase)
                if (end < 0) { unclosed = true; break }
                offset = end + rule.end.length
            }
            text = visible.toString()
            if (streaming) text = holdPartial(text, rule.start, rule.ignoreCase)
        }
        return ReplyDisplayResult(if (count > 0) text.trim() else text, count, unclosed)
    }

    private fun holdPartial(text: String, start: String, ignoreCase: Boolean): String {
        // The opening marker can arrive split across SSE chunks. Hold only a matching suffix.
        for (size in minOf(text.length, start.length - 1) downTo 1)
            if (text.regionMatches(text.length - size, start, 0, size, ignoreCase))
                return text.dropLast(size)
        return text
    }
}
