package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import java.util.regex.Pattern

@Serializable
enum class TierGlow(val label: String) {
    NONE("无"), HALO("微光"), SHIMMER("流光"), PULSE("脉冲"), IRIDESCENT("幻彩浮动");

    val animated: Boolean get() = this >= SHIMMER

    companion object {
        fun read(value: String): TierGlow? = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true) || it.label == value
        }
    }
}

@Serializable
data class TierAppearance(
    val color: String? = null,
    val gradient: List<String> = emptyList(),
    val glow: TierGlow = TierGlow.NONE,
) {
    fun validate() {
        require(color == null || TierHighlighter.isColor(color)) { "文字颜色请填写 #RRGGBB" }
        require(gradient.size <= 5 && gradient.all(TierHighlighter::isColor)) { "渐变色最多 5 个，请使用 #RRGGBB" }
    }
}

@Serializable
data class TierRule(
    val keywords: List<String>,
    val appearance: TierAppearance,
    val pattern: String = "",
    val prefix: String = "",
    val enabled: Boolean = true,
) {
    fun validate() {
        require(keywords.isNotEmpty() && keywords.size <= 12 && keywords.all {
            it.isNotBlank() && it.length <= 24 && it.none { char -> char in "[]【】·<>\r\n" }
        }) { "请填写 1 到 12 个品阶关键词，每个最多 24 字" }
        require(prefix.length <= 24 && prefix.none { it in "<>\r\n" }) { "自定义前缀最多 24 字" }
        if (pattern.isNotBlank()) TierHighlighter.compileCustomPattern(pattern)
        appearance.validate()
    }
}

@Serializable
data class TierSettings(
    val rules: List<TierRule> = defaults,
    val motion: Boolean = true,
) {
    fun validate() {
        require(rules.size <= 24) { "最多可保存 24 条品阶规则" }
        rules.forEach(TierRule::validate)
    }

    companion object {
        val defaults = listOf(
            TierRule(listOf("普通"), TierAppearance()),
            TierRule(listOf("精致"), TierAppearance("#36C894")),
            TierRule(listOf("史诗"), TierAppearance("#B58CFA", glow = TierGlow.HALO)),
            TierRule(listOf("传说"), TierAppearance("#F5B653", listOf("#F5B653", "#FFE0A2", "#ECA33F"), TierGlow.SHIMMER)),
            TierRule(listOf("无双"), TierAppearance("#EF766C", listOf("#F96970", "#F8B863", "#BE513F"), TierGlow.PULSE)),
            TierRule(listOf("上古"), TierAppearance("#BCA3FF", listOf("#83E1EA", "#D4A2FF", "#FFAAAF", "#F6CC73"), TierGlow.IRIDESCENT)),
        )
    }
}

data class TierTextSpan(val start: Int, val end: Int, val appearance: TierAppearance)
data class TierText(val text: String, val spans: List<TierTextSpan>)

/** Display-only parser. Saved stories and prompt text keep their original markup. */
class TierHighlighter(settings: TierSettings) {
    private val active = settings.rules.filter(TierRule::enabled)
    private val keywordStyles = buildMap {
        active.forEach { rule -> rule.keywords.forEach { putIfAbsent(it, rule.appearance) } }
    }
    private val overrides = active.mapNotNull { rule ->
        val prefix = rule.prefix.takeIf(String::isNotBlank)?.let {
            Pattern.compile(Pattern.quote(it) + "[\\p{Zs}\\t]*" + NAME)
        }
        val pattern = rule.pattern.takeIf(String::isNotBlank)?.let(::compileCustomPattern)
        if (prefix == null && pattern == null) null else CustomRule(rule.appearance, prefix, pattern)
    }

    fun appearance(keyword: String): TierAppearance? = keywordStyles[keyword.trim()
        .removeSurrounding("【", "】").removeSurrounding("[", "]").trim()]

    fun plainText(input: String): String = explicitText(input, streaming = false).text

    fun parse(input: String, streaming: Boolean = false, tier: String? = null): TierText {
        val display = explicitText(input, streaming)
        val text = display.text
        if (text.isEmpty()) return display
        val accepted = display.spans.toMutableList()
        fun add(start: Int, end: Int, style: TierAppearance) {
            if (end <= start || accepted.size >= MAX_SPANS || accepted.any { start < it.end && end > it.start }) return
            accepted += TierTextSpan(start, end, style)
        }

        for (rule in overrides) {
            rule.prefix?.matcher(text)?.let { matcher ->
                while (accepted.size < MAX_SPANS && matcher.find()) add(matcher.start(), matcher.end(), rule.appearance)
            }
            rule.pattern?.let { pattern ->
                matchCustom(pattern, text) { start, end -> add(start, end, rule.appearance) }
            }
        }
        if (keywordStyles.isNotEmpty() && ('【' in text || '[' in text)) {
            for (match in marker.findAll(text)) {
                if (accepted.size >= MAX_SPANS) break
                val keyword = match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { match.groupValues[3] }
                appearance(keyword)?.let { add(match.range.first, match.range.last + 1, it) }
            }
        }
        val base = tier?.let(::appearance)
        if (base != null) {
            val gaps = mutableListOf<TierTextSpan>()
            var next = 0
            for (span in accepted.sortedBy(TierTextSpan::start)) {
                if (next < span.start) gaps += TierTextSpan(next, span.start, base)
                next = maxOf(next, span.end)
            }
            if (next < text.length) gaps += TierTextSpan(next, text.length, base)
            accepted += gaps
        }
        return TierText(text, accepted.sortedBy(TierTextSpan::start))
    }

    private fun explicitText(input: String, streaming: Boolean): TierText {
        if ('<' !in input) return TierText(input, emptyList())
        val output = StringBuilder(input.length)
        val spans = mutableListOf<TierTextSpan>()
        val tags = mutableListOf<Pair<String, TierAppearance?>>()
        var copied = 0
        fun append(end: Int) {
            if (end <= copied) return
            val start = output.length
            output.append(input, copied, end)
            val appearance = tags.asReversed().firstNotNullOfOrNull { it.second }
            if (appearance != null && spans.size < MAX_SPANS) {
                val last = spans.lastOrNull()
                if (last?.end == start && last.appearance == appearance) {
                    spans[spans.lastIndex] = last.copy(end = output.length)
                } else spans += TierTextSpan(start, output.length, appearance)
            }
        }
        for (tag in explicit.findAll(input)) {
            append(tag.range.first)
            copied = tag.range.last + 1
            val name = tag.groupValues[2].lowercase()
            if (tag.groupValues[1].isNotEmpty()) {
                val index = tags.indexOfLast { it.first == name }
                if (index >= 0) tags.subList(index, tags.size).clear()
            } else {
                val attributes = attribute.findAll(tag.groupValues[3]).associate { match ->
                    match.groupValues[1].lowercase() to match.groupValues[2].ifEmpty { match.groupValues[3] }
                }
                val style = if (name == "tier") attributes["level"]?.let(::appearance) else directStyle(attributes)
                if (tags.size < MAX_TAG_DEPTH) tags += name to style
            }
        }
        val partial = input.lastIndexOf('<').takeIf { streaming && it >= copied }?.let { index ->
            val tail = input.substring(index)
            index.takeIf { incomplete.matches(tail) }
        }
        append(partial ?: input.length)
        return TierText(output.toString(), spans)
    }

    private fun directStyle(attributes: Map<String, String>): TierAppearance? {
        val color = attributes["color"]?.takeIf(::isColor)
        val gradient = attributes["gradient"]?.split(',')?.map(String::trim).orEmpty().takeIf {
            it.size <= 5 && it.all(::isColor)
        }.orEmpty()
        val glow = attributes["glow"]?.let(TierGlow::read)
        return if (color == null && gradient.isEmpty() && glow == null) null
        else TierAppearance(color, gradient, glow ?: TierGlow.NONE)
    }

    private fun matchCustom(pattern: Pattern, text: String, match: (Int, Int) -> Unit) {
        var offset = 0
        for (line in text.lineSequence()) {
            var start = 0
            while (start < line.length && offset + start < CUSTOM_MAX_INPUT) {
                val next = minOf(line.length, start + CUSTOM_BLOCK)
                val end = minOf(line.length, next + CUSTOM_OVERLAP)
                val matcher = pattern.matcher(BoundedInput(line)).region(start, end).useAnchoringBounds(false)
                try {
                    while (matcher.find() && matcher.start() < next) {
                        match(offset + matcher.start(), offset + matcher.end())
                    }
                } catch (_: PatternLimit) {
                    return
                } catch (_: StackOverflowError) {
                    return
                }
                start = next
            }
            offset += line.length
            if (text.getOrNull(offset) == '\r') offset++
            if (text.getOrNull(offset) == '\n') offset++
            if (offset >= CUSTOM_MAX_INPUT) break
        }
    }

    private data class CustomRule(val appearance: TierAppearance, val prefix: Pattern?, val pattern: Pattern?)

    private class PatternLimit : RuntimeException(null, null, false, false)
    private class BoundedInput(private val source: String) : CharSequence {
        private var reads = 20_000
        override val length: Int get() = source.length
        override fun get(index: Int): Char {
            if (--reads < 0) throw PatternLimit()
            return source[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = source.subSequence(startIndex, endIndex)
        override fun toString(): String = source
    }

    companion object {
        private const val NAME = "[\\p{L}\\p{M}\\p{N}_·’'-]{1,32}"
        private const val MAX_SPANS = 240
        private const val MAX_TAG_DEPTH = 20
        private const val CUSTOM_BLOCK = 128
        private const val CUSTOM_OVERLAP = 64
        private const val CUSTOM_MAX_INPUT = 32_768
        private val color = Regex("#[a-fA-F0-9]{6}")
        private val marker = Regex("\\[([^\\[\\]\\r\\n·]{1,24})·[^\\[\\]\\r\\n]{1,80}\\]|【([^【】\\r\\n]{1,24})】[\\p{Zs}\\t]*$NAME|\\[([^\\[\\]\\r\\n]{1,24})\\][\\p{Zs}\\t]*$NAME")
        private val explicit = Regex("""<(/?)(tier|hl)(?=[\s>])([^<>\r\n]{0,256})>""", RegexOption.IGNORE_CASE)
        private val incomplete = Regex("""</?(?:t(?:i(?:e(?:r(?:\s[^<>\r\n]{0,256})?)?)?)?|h(?:l(?:\s[^<>\r\n]{0,256})?)?)?""", RegexOption.IGNORE_CASE)
        private val attribute = Regex("""([a-zA-Z]+)\s*=\s*(?:"([^"<>]*)"|'([^'<>]*)')""")
        private val nestedRepetition = Regex("""\)\s*[+*?{]""")
        private val advanced = Regex("""\\[1-9]|\(\?(?!:)""")
        private val repeats = Regex("""(?<!\\)[*+]|(?<![\\(])\?|(?<!\\)\{\d+(?:,\d*)?\}""")

        fun isColor(value: String): Boolean = color.matches(value)

        internal fun compileCustomPattern(value: String): Pattern {
            require(value.length <= 160 && !nestedRepetition.containsMatchIn(value) && !advanced.containsMatchIn(value) &&
                repeats.findAll(value).take(4).count() <= 3) { "正则最多 160 字，最多三处重复，暂不支持重复分组或回溯引用" }
            return try {
                Pattern.compile(value)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("正则格式不正确")
            }
        }
    }
}
