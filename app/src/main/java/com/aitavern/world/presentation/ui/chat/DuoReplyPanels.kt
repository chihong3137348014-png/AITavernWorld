package com.aitavern.world.presentation.ui.chat

import com.aitavern.world.data.repository.DuoPanel
import com.aitavern.world.domain.engine.regex.StRegexEngine
import com.aitavern.world.domain.model.StRegexScript

internal object DuoReplyPanels {
    private val tags = DuoPanel.entries.flatMap { panel -> panel.tags.map { it.lowercase() to panel } }.toMap()
    val openingPattern = """<(?i:${tags.keys.joinToString("|")})(?=[\s>])[^<>]*>"""
    private val opening = Regex(openingPattern)
    private val bareFence = Regex("(?m)^[ \\t]*\\x60{3}[ \\t]*\\r?\\n")
    private val closingFence = Regex("(?m)^[ \\t]*\\x60{3}[ \\t]*(?=\\r?$)")
    private val htmlFence = Regex("""(?is)(\x60{3,})(?:html)?[ \t]*\r?\n(.*?)\r?\n[ \t]*\1""")
    private val cleanupIds = setOf(
        "4d05b024-3fb5-47d6-adbd-8043c1811510",
        "79eb9cfd-f0bd-47e9-b085-587f1029b480",
        "abd67263-036a-4c4b-8b97-a8f5fb2b6a61",
        "4974b5ac-805c-4780-b2ef-56b07e74fe58",
        "3dbd3e08-031e-4ce7-aa06-98ca374fc065",
    )
    private const val MAX_BLOCK = 32_000

    fun panelFor(openTag: String) = tags[tagName(openTag)]
    fun closeFor(openTag: String) = "</${tagName(openTag)}>"
    fun hasBlock(text: String) = opening.containsMatchIn(text)

    fun clean(text: String, rules: List<StRegexScript>, context: StRegexEngine.Context, streaming: Boolean): String {
        val filtered = StRegexEngine.apply(rules.filter { it.id in cleanupIds && it.replaceString.isEmpty() }, text, context).text
        // The preset also wraps its structured blocks in an unlabeled Markdown fence.
        // Keep language-specific code samples intact.
        val unwrapped = unwrap(filtered)
        val lastOpen = unwrapped.lastIndexOf('<')
        if (streaming && lastOpen >= 0) {
            val suffix = unwrapped.substring(lastOpen + 1).lowercase()
            if (tags.keys.any { it.startsWith(suffix) || suffix.startsWith("$it ") && '>' !in suffix }) {
                return unwrapped.substring(0, lastOpen)
            }
        }
        return unwrapped
    }

    private fun unwrap(text: String): String = buildString {
        var copied = 0
        var offset = 0
        while (offset < text.length) {
            val fence = bareFence.find(text, offset) ?: break
            val from = fence.range.last + 1
            val close = closingFence.find(text, from) ?: break
            val body = text.substring(from, close.range.first).trim()
            val tag = opening.matchAt(body, 0)
            if (tag != null && body.endsWith(closeFor(tag.value), ignoreCase = true)) {
                append(text, copied, fence.range.first)
                append(body)
                copied = close.range.last + 1
            }
            offset = close.range.last + 1
        }
        append(text, copied, text.length)
    }

    fun render(panel: DuoPanel, raw: String, rules: List<StRegexScript>,
        context: StRegexEngine.Context): ReplyPart? {
        val rule = rules.firstOrNull { it.id == panel.ruleId } ?: return null
        if (!StRegexEngine.applies(rule, context)) return null
        if (raw.length > MAX_BLOCK) return ReplyPart.Duo(panel)
        val inner = raw.substringAfter('>').substringBeforeLast("</").trim()
        if (panel == DuoPanel.HTML) return ReplyPart.Panel(htmlFence.matchEntire(inner)?.groupValues?.get(2) ?: inner)
        if (panel == DuoPanel.THINKING) return ReplyPart.Duo(panel, listOf("" to inner))
        val compiled = StRegexEngine.compile(rule.findRegex) ?: return ReplyPart.Duo(panel)
        val matcher = compiled.pattern.matcher(raw)
        if (!matcher.find()) return ReplyPart.Duo(panel)
        if (matcher.groupCount() == 0) return ReplyPart.Duo(panel)
        fun fields(vararg names: String) = names.take(matcher.groupCount()).mapIndexedNotNull { index, name ->
            matcher.group(index + 1)?.trim()?.takeIf { it.isNotEmpty() }?.let { name to it }
        }
        return when (panel) {
            DuoPanel.TIME -> ReplyPart.Duo(panel, fields("日期", "时刻", "补充", "场景"))
            DuoPanel.SUMMARY -> ReplyPart.Duo(panel, fields("日期", "时刻", "场景", "人物", "剧情", "伏笔", "进度"))
            DuoPanel.CHOICES -> ReplyPart.Duo(panel, fields("A", "B", "C", "D"))
            DuoPanel.MUSIC -> ReplyPart.Duo(panel, fields("诗词", "曲目"))
            else -> ReplyPart.Duo(panel, fields(""))
        }
    }

    private fun tagName(tag: String) = tag.drop(1).takeWhile { !it.isWhitespace() && it != '>' }.lowercase()
}
