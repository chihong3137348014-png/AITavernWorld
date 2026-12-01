package com.aitavern.world.presentation.ui.chat

import com.aitavern.world.data.repository.DuoPanel
import com.aitavern.world.domain.engine.module.SpecialFormats
import com.aitavern.world.domain.engine.gallery.GalleryCalls
import com.aitavern.world.domain.engine.regex.StRegexApplier
import com.aitavern.world.domain.engine.regex.StRegexEngine
import com.aitavern.world.domain.model.MessageRole
import com.aitavern.world.domain.model.ReplyDisplay
import com.aitavern.world.domain.model.ReplyDisplayResult
import com.aitavern.world.domain.model.ReplyDisplaySettings
import com.aitavern.world.domain.model.StRegexScript

internal sealed interface ReplyPart {
    data class Text(val value: String) : ReplyPart
    data class Image(val url: String, val alt: String) : ReplyPart
    data class Choices(val values: List<String>) : ReplyPart
    data class Scene(val value: SceneCard) : ReplyPart
    data class Panel(val html: String?) : ReplyPart
    data class Status(val value: WentianliHud?) : ReplyPart
    data class Action(val value: SchoolActionPanel?) : ReplyPart
    data class Special(val value: SpecialFormats.Panel) : ReplyPart
    data class Duo(val panel: com.aitavern.world.data.repository.DuoPanel, val fields: List<Pair<String, String>> = emptyList()) : ReplyPart
}

internal data class StReplyDisplay(
    val parts: List<ReplyPart>,
    val hiddenSections: Int,
    val unclosed: Boolean,
    val changed: Boolean,
) {
    companion object {
        private const val HTML_START =
            "(?i)(?:(?<!\\x60)\\x60{3,}(?!\\x60)|(?<!~)~{3,}(?!~))(?:[a-z0-9_-]+)?[ \\t]*\\r?\\n|(?:<!doctype\\s+html\\s*>\\s*)?<(html|head|body|div|section|article|table|details|p|ul|ol|blockquote|style|script|main|header|footer|nav|aside|dialog|form|button|input|select|textarea|label|h[1-6]|canvas|svg)(?=[\\s/>])"
        private val start = Regex(HTML_START)
        private val startWithStatus = Regex("$HTML_START|(?-i:${WentianliHud.OPEN})")
        private val startWithAction = Regex("$HTML_START|(?-i:${SchoolActionPanel.OPEN})")
        private val startWithBoth = Regex("$HTML_START|(?-i:${WentianliHud.OPEN}|${SchoolActionPanel.OPEN})")
        private val imageLink = Regex(
            """!\[([^\]\r\n]*)\]\((https?://[^\s<>()]+)\)|(?i)<img\b[^>]*?\bsrc\s*=\s*["'](https?://[^"'\s<>]+)["'][^>]*>|(https?://[^\s<>()]+?\.(?:png|jpe?g|webp|gif|avif|bmp)(?:[?#][^\s<>()]*)?)(?=$|[\s<>()，。！？])""",
            RegexOption.IGNORE_CASE,
        )
        private val singleLink = Regex("""https?://[^\s<>()]+""", RegexOption.IGNORE_CASE)
        private val styleClose = Regex("""</style\s*>""", RegexOption.IGNORE_CASE)
        private val scriptClose = Regex("""</script\s*>""", RegexOption.IGNORE_CASE)
        private val emptyContent = Regex("""<content>\s*</content>""", RegexOption.IGNORE_CASE)
        private val updateOpening = Regex("""<(?:update(?:variable)?|variableupdate)>""", RegexOption.IGNORE_CASE)
        private val cssRoot = Regex(""":root(?=[\s{:\[])""")
        private val rubyBar = Regex("""<ruby_bar>\s*[^<\r\n]{0,1000}\s*</ruby_bar>""", RegexOption.IGNORE_CASE)
        private const val characterStatusOpen = "<status!>"
        private val characterStatusClose = Regex("</status!?>", RegexOption.IGNORE_CASE)
        private val characterHeading = Regex("""(?m)^\s*[■□▪●]\s*([^\r\n]{1,100})\r?$""")
        private const val TAG_ATTRIBUTES = """(?:"[^"]*"|'[^']*'|[^"'<>])*?>"""

        fun plain(result: ReplyDisplayResult, streaming: Boolean = false, assistant: Boolean = true): StReplyDisplay {
            var stripped = false
            val text = if (assistant) GalleryCalls.strip(result.text, streaming) else result.text
            val parts = splitPanels(text, streaming, wentianli = false, schoolAction = false, choices = assistant) { stripped = true }
            return StReplyDisplay(parts, result.hiddenSections, result.unclosed,
                changed = stripped || parts.any { it is ReplyPart.Panel || it is ReplyPart.Choices || it is ReplyPart.Scene })
        }

        fun render(
            before: ReplyDisplayResult,
            settings: ReplyDisplaySettings,
            scripts: List<StRegexScript>,
            role: MessageRole,
            depth: Int?,
            streaming: Boolean,
            duoRules: List<StRegexScript> = emptyList(),
            specialFormats: Boolean = false,
        ): StReplyDisplay {
            val assistant = role == MessageRole.ASSISTANT
            val body = if (assistant) GalleryCalls.strip(before.text, streaming) else before.text
            val context = StRegexEngine.Context(StRegexEngine.Placement.AI_OUTPUT, isMarkdown = true, depth = depth)
            val activeDuo = if (role == MessageRole.ASSISTANT) duoRules else emptyList()
            val nativeRules = if (role == MessageRole.ASSISTANT) {
                scripts.filter {
                    (WentianliHud.supports(it) || SchoolActionPanel.supports(it) || SceneCard.hostRule(it)) &&
                        StRegexEngine.applies(it, context)
                }
            } else emptyList()
            val wentianli = nativeRules.any { WentianliHud.supports(it) }
            val schoolAction = nativeRules.any { SchoolActionPanel.supports(it) }
            val sceneRule = nativeRules.firstOrNull(SceneCard::hostRule)
            // These shells read their own message. Leave their blocks in the display copy
            // while the remaining rules run, then read the fields without executing the shells.
            val displayScripts = if (nativeRules.isEmpty()) scripts else scripts - nativeRules.toSet()
            val rewritten = StRegexApplier.forDisplay(displayScripts, body, depth, role).let {
                val withRuby = if (!streaming && sceneRule != null && sceneRule.findRegex.contains("ruby_bar", ignoreCase = true))
                    rubyBar.replace(it) { panel -> StRegexEngine.run(sceneRule, panel.value, context) } else it
                if (activeDuo.isEmpty()) withRuby else DuoReplyPanels.clean(withRuby, activeDuo, context, streaming)
            }
            val hasNativeMarkup = (wentianli && (WentianliHud.OPEN in rewritten || "<content>" in rewritten || "</content>" in rewritten)) ||
                (schoolAction && SchoolActionPanel.OPEN in rewritten) ||
                (sceneRule != null && (rewritten.contains(SceneCard.OPEN, ignoreCase = true) || "<ruby_bar>" in rewritten))
            val special = specialFormats && role == MessageRole.ASSISTANT
            if (rewritten == body && !hasNativeMarkup && activeDuo.isEmpty() && !special) return plain(before, streaming, assistant)
            val visible = ReplyDisplay.render(if (assistant) GalleryCalls.strip(rewritten, streaming) else rewritten, settings, streaming)
            var stripped = false
            val parts = splitPanels(visible.text, streaming, wentianli, schoolAction, activeDuo, context, special, assistant, sceneRule) { stripped = true }
            return StReplyDisplay(
                parts,
                before.hiddenSections + visible.hiddenSections,
                before.unclosed || visible.unclosed,
                changed = stripped || rewritten != body || hasNativeMarkup || parts.any { it is ReplyPart.Panel || it is ReplyPart.Duo || it is ReplyPart.Special || it is ReplyPart.Choices || it is ReplyPart.Scene } ||
                    (activeDuo.isNotEmpty() && DuoReplyPanels.hasBlock(visible.text)),
            )
        }

        /** Split the display copy into story text and isolated card documents. */
        private fun splitPanels(
            text: String, streaming: Boolean, wentianli: Boolean, schoolAction: Boolean,
            duoRules: List<StRegexScript> = emptyList(),
            context: StRegexEngine.Context = StRegexEngine.Context(StRegexEngine.Placement.AI_OUTPUT, isMarkdown = true),
            special: Boolean = false,
            choices: Boolean = true,
            sceneRule: StRegexScript? = null,
            onStripped: () -> Unit,
        ): List<ReplyPart> = buildList {
            fun appendText(from: Int, to: Int) {
                if (from >= to) return
                val chunk = text.substring(from, to)
                val visible = if (wentianli) chunk.replace("<content>", "").replace("</content>", "") else chunk
                if (streaming) add(ReplyPart.Text(visible))
                else if (choices) StoryChoices.split(visible).forEach { part ->
                    if (part is ReplyPart.Text) addAll(imageParts(part.value)) else add(part)
                } else addAll(imageParts(visible))
            }
            val normalOpenings = when {
                wentianli && schoolAction -> startWithBoth
                wentianli -> startWithStatus
                schoolAction -> startWithAction
                else -> start
            }
            val openings = if (duoRules.isEmpty() && !special && !choices) normalOpenings else Regex(buildString {
                if (choices) append("(?i:${SceneCard.OPEN}|<ruby_bar>|$characterStatusOpen)|")
                if (special) append("(?i:${SpecialFormats.openingPattern})|")
                if (choices) append("(?i:${emptyContent.pattern}|${updateOpening.pattern}|${cssRoot.pattern})|")
                if (duoRules.isNotEmpty()) append("${DuoReplyPanels.openingPattern}|")
                append(normalOpenings.pattern)
            })
            var copied = 0
            var search = 0
            while (search < text.length) {
                val opening = openings.find(text, search) ?: break
                if (choices && (emptyContent.matches(opening.value) || updateOpening.matches(opening.value))) {
                    appendText(copied, opening.range.first)
                    val after = opening.range.last + 1
                    search = if (emptyContent.matches(opening.value)) after else {
                        val close = "</" + opening.value.substring(1)
                        val end = text.indexOf(close, after, ignoreCase = true)
                        if (end < 0) text.length else end + close.length
                    }
                    onStripped()
                    copied = search
                    continue
                }
                if (choices && opening.value.trimStart().equals(":root", ignoreCase = true)) {
                    val css = CardStylePrefix.read(text, opening.range.first)
                    if (css == null) search = opening.range.last + 1
                    else {
                        appendText(copied, opening.range.first)
                        val suffix = adjacentMarkup(text, css.end, rawOnly = false)
                        if (!streaming && suffix.closed > css.end) {
                            add(ReplyPart.Panel(css.html + text.substring(css.end, suffix.closed)))
                        }
                        onStripped()
                        copied = suffix.next
                        search = suffix.next
                    }
                    continue
                }
                if (choices && opening.value.equals(characterStatusOpen, ignoreCase = true)) {
                    val bodyStart = opening.range.last + 1
                    val end = characterStatusClose.find(text, bodyStart)
                    val next = text.indexOf(characterStatusOpen, bodyStart, ignoreCase = true)
                    val nextBlock = next >= 0 && (end == null || next < end.range.first)
                    val bodyEnd = if (nextBlock) next else end?.range?.first ?: text.length
                    appendText(copied, opening.range.first)
                    if (!streaming) readCharacterStatus(text.substring(bodyStart, minOf(bodyEnd, bodyStart + 16_000)))?.let { add(it) }
                    search = if (nextBlock) next else end?.range?.last?.plus(1) ?: text.length
                    copied = search
                    continue
                }
                if (choices && opening.value.equals("<ruby_bar>", ignoreCase = true)) {
                    val start = opening.range.last + 1
                    val close = text.indexOf("</ruby_bar>", start, ignoreCase = true)
                    search = if (close >= 0) close + "</ruby_bar>".length else start
                    if (close >= 0 && close - start <= 1000) {
                        appendText(copied, opening.range.first)
                        val value = text.substring(start, close).trim()
                        if (!streaming && value.isNotEmpty()) {
                            add(ReplyPart.Scene(SceneCard(listOf("本幕状态" to value), null, "状态栏")))
                        }
                        copied = search
                    }
                    continue
                }
                if (choices && opening.value.equals(SceneCard.OPEN, ignoreCase = true)) {
                    val bodyStart = opening.range.last + 1
                    val end = text.indexOf(SceneCard.CLOSE, bodyStart, ignoreCase = true)
                    val next = text.indexOf(SceneCard.OPEN, bodyStart, ignoreCase = true)
                    search = if (end >= 0 && (next < 0 || end < next)) end + SceneCard.CLOSE.length
                        else if (next >= 0) next else text.length
                    if (end >= 0 && search == end + SceneCard.CLOSE.length && end - bodyStart <= 16_000) {
                        val card = SceneCard.read(text.substring(bodyStart, end), sceneRule)
                        if (card != null) {
                            appendText(copied, opening.range.first)
                            if (!streaming) add(ReplyPart.Scene(card))
                            copied = search
                        }
                    } else if (streaming && next < 0 && end < 0) {
                        appendText(copied, opening.range.first)
                        copied = text.length
                    }
                    continue
                }
                val specialKind = if (special) SpecialFormats.kind(opening.value) else null
                if (specialKind != null) {
                    val bodyStart = opening.range.last + 1
                    val endTag = "[/${specialKind.name}]"
                    val end = text.indexOf(endTag, bodyStart, ignoreCase = true)
                    search = if (end < 0) bodyStart else end + endTag.length
                    val panel = if (end >= 0 && end - bodyStart <= 64_000)
                        SpecialFormats.read(specialKind, opening.value, text.substring(bodyStart, end)) else null
                    if (panel != null) {
                        appendText(copied, opening.range.first)
                        if (!streaming) add(ReplyPart.Special(panel))
                        copied = search
                    }
                    continue
                }
                val duoPanel = if (duoRules.isEmpty()) null else DuoReplyPanels.panelFor(opening.value)
                if (duoPanel != null) {
                    val close = DuoReplyPanels.closeFor(opening.value)
                    val end = text.indexOf(close, opening.range.last + 1, ignoreCase = true)
                    appendText(copied, opening.range.first)
                    search = if (end < 0) text.length else end + close.length
                    val tagEnd = search
                    val suffix = if (end >= 0 && duoPanel == DuoPanel.HTML)
                        adjacentMarkup(text, tagEnd, rawOnly = true) else null
                    if (suffix != null) search = suffix.next
                    if (!streaming && end >= 0) {
                        val panel = DuoReplyPanels.render(duoPanel, text.substring(opening.range.first, tagEnd), duoRules, context)
                        if (panel is ReplyPart.Panel && panel.html != null && suffix != null) {
                            add(ReplyPart.Panel(panel.html + text.substring(tagEnd, suffix.closed)))
                        } else if (panel != null) add(panel)
                    }
                    copied = search
                    continue
                }
                if (wentianli && opening.value == WentianliHud.OPEN) {
                    val bodyStart = opening.range.last + 1
                    val bodyEnd = text.indexOf(WentianliHud.CLOSE, bodyStart)
                    appendText(copied, opening.range.first)
                    if (!streaming) add(ReplyPart.Status(
                        if (bodyEnd >= 0 && bodyEnd - bodyStart <= WentianliHud.MAX_BODY_SIZE)
                            WentianliHud.parse(text.substring(bodyStart, bodyEnd)) else null,
                    ))
                    search = if (bodyEnd < 0) text.length else bodyEnd + WentianliHud.CLOSE.length
                    copied = search
                    continue
                }
                if (schoolAction && opening.value == SchoolActionPanel.OPEN) {
                    val bodyStart = opening.range.last + 1
                    val bodyEnd = text.indexOf(SchoolActionPanel.CLOSE, bodyStart)
                    val nextOpen = text.indexOf(SchoolActionPanel.OPEN, bodyStart)
                    val nested = nextOpen >= 0 && (bodyEnd < 0 || nextOpen < bodyEnd)
                    appendText(copied, opening.range.first)
                    if (!streaming) add(ReplyPart.Action(
                        if (!nested && bodyEnd >= 0 && bodyEnd - bodyStart <= SchoolActionPanel.MAX_BODY_SIZE)
                            SchoolActionPanel.parse(text.substring(bodyStart, bodyEnd)) else null,
                    ))
                    search = when {
                        nested -> nextOpen
                        bodyEnd >= 0 -> bodyEnd + SchoolActionPanel.CLOSE.length
                        else -> text.length
                    }
                    copied = search
                    continue
                }
                val tag = opening.groupValues[1]
                val contentStart: Int
                val contentEnd: Int?
                if (tag.isEmpty()) {
                    contentStart = opening.range.last + 1
                    val fence = if (opening.value.startsWith('~')) "~" else "\\x60"
                    val length = opening.value.takeWhile { it == opening.value.first() }.length
                    val language = opening.value.drop(length).trim()
                    val looksLikeHtml = start.matchAt(text, nextNonWhitespace(text, contentStart))?.groupValues?.get(1)?.isNotEmpty() == true
                    if (!language.equals("html", true) && (language.isNotEmpty() || !looksLikeHtml)) {
                        val fenceEnd = Regex("(?m)^[ \\t]*$fence{$length,}[ \\t]*(?=\\r?$)")
                        val closing = fenceEnd.find(text, contentStart)
                        val inner = nextNonWhitespace(text, contentStart)
                        val limit = closing?.range?.first ?: text.length
                        if (choices && inner < limit && text.regionMatches(inner, characterStatusOpen, 0, characterStatusOpen.length, ignoreCase = true)) {
                            val statusStart = inner + characterStatusOpen.length
                            if (statusStart <= limit) {
                                val end = characterStatusClose.find(text, statusStart)
                                    ?.takeIf { it.range.first <= limit }?.range?.first ?: limit
                                appendText(copied, opening.range.first)
                                if (!streaming) readCharacterStatus(text.substring(statusStart, minOf(end, statusStart + 16_000)))?.let { add(it) }
                                copied = closing?.range?.last?.plus(1) ?: text.length
                            }
                        }
                        search = closing?.range?.last?.plus(1) ?: text.length
                        continue
                    }
                    // Card replacements may end at the fence, with story prose immediately after it.
                    val panelEnd = Regex("(?m)^[ \\t]*$fence{$length,}")
                    val closing = panelEnd.find(text, contentStart)
                    contentEnd = closing?.range?.first
                    search = closing?.let { it.range.last + 1 } ?: text.length
                } else {
                    contentStart = opening.range.first
                    contentEnd = closingTagEnd(text, tag, contentStart)
                    search = contentEnd ?: text.length
                }
                appendText(copied, opening.range.first)
                if (contentEnd != null) {
                    val suffix = adjacentMarkup(text, search, rawOnly = tag.isEmpty())
                    val trailingStyle = if (choices && suffix.closed == suffix.next)
                        CardStylePrefix.read(text, nextNonWhitespace(text, suffix.closed)) else null
                    val trailingMarkup = trailingStyle?.let { adjacentMarkup(text, it.end, rawOnly = true) }
                    if (!streaming) {
                        val html = text.substring(contentStart, contentEnd)
                        val css = if (choices && tag.isEmpty()) CardStylePrefix.read(html, 0) else null
                        add(ReplyPart.Panel((css?.let { it.html + html.substring(it.end) } ?: html) +
                            text.substring(search, suffix.closed) + trailingStyle?.let {
                                it.html + text.substring(it.end, requireNotNull(trailingMarkup).closed)
                            }.orEmpty()))
                    }
                    search = trailingMarkup?.next ?: suffix.next
                } else if (!streaming) add(ReplyPart.Panel(null))
                copied = search
            }
            appendText(copied, text.length)
        }

        private fun readCharacterStatus(body: String): ReplyPart.Scene? {
            val trimmed = body.trim()
            if (trimmed.isEmpty() || trimmed in setOf("无", "暂无")) return null
            val headings = characterHeading.findAll(trimmed).take(32).toList()
            val fields = headings.mapIndexedNotNull { index, heading ->
                val next = headings.getOrNull(index + 1)?.range?.first ?: trimmed.length
                val value = trimmed.substring(heading.range.last + 1, next).trim()
                if (value.isBlank()) null else heading.groupValues[1].trim() to value
            }
            return ReplyPart.Scene(SceneCard(fields.ifEmpty { listOf("本幕状态" to trimmed) }, null, "人物状态"))
        }

        private fun imageParts(text: String): List<ReplyPart> = buildList {
            var copied = 0
            for (link in imageLink.findAll(text)) {
                if (copied < link.range.first) add(ReplyPart.Text(text.substring(copied, link.range.first)))
                val url = link.groupValues.drop(2).first { it.isNotEmpty() }
                add(ReplyPart.Image(url, link.groupValues[1].ifBlank { "聊天图片" }))
                copied = link.range.last + 1
            }
            if (copied == 0 && singleLink.matches(text.trim())) add(ReplyPart.Image(text.trim(), "聊天图片"))
            else if (copied < text.length) add(ReplyPart.Text(text.substring(copied)))
        }

        private data class MarkupEnd(val closed: Int, val next: Int)

        private fun adjacentMarkup(text: String, from: Int, rawOnly: Boolean): MarkupEnd {
            var closed = from
            while (closed < text.length) {
                val adjacent = nextNonWhitespace(text, closed)
                val tag = start.matchAt(text, adjacent)?.groupValues?.get(1).orEmpty()
                if (tag.isEmpty() || (rawOnly && rawTextClose(tag) == null)) break
                val end = closingTagEnd(text, tag, adjacent)
                if (end == null) return MarkupEnd(closed, if (rawTextClose(tag) != null) text.length else closed)
                closed = end
            }
            return MarkupEnd(closed, closed)
        }

        private fun nextNonWhitespace(text: String, from: Int): Int {
            var index = from
            while (index < text.length && text[index].isWhitespace()) index++
            return index
        }

        private fun closingTagEnd(text: String, tag: String, startIndex: Int): Int? {
            rawTextClose(tag)?.let { return it.find(text, startIndex)?.range?.last?.plus(1) }
            if (tag.equals("input", ignoreCase = true)) {
                return Regex("(?is)<input(?=[\\s/>])$TAG_ATTRIBUTES").matchAt(text, startIndex)?.range?.last?.plus(1)
            }
            val tags = Regex("(?is)<!--.*?(?:-->|$)|<(style|script)(?=[\\s>])$TAG_ATTRIBUTES|<(/?)$tag(?=[\\s>])$TAG_ATTRIBUTES")
            var level = 0
            var cursor = startIndex
            while (cursor < text.length) {
                val match = tags.find(text, cursor) ?: break
                cursor = match.range.last + 1
                if (match.value.startsWith("<!--")) continue
                val rawClose = rawTextClose(match.groupValues[1])
                if (rawClose != null) {
                    cursor = rawClose.find(text, cursor)?.range?.last?.plus(1) ?: return null
                    continue
                }
                if (match.groupValues[2].isEmpty()) level++ else level--
                if (level == 0) return cursor
            }
            return null
        }

        private fun rawTextClose(tag: String): Regex? = when {
            tag.equals("style", ignoreCase = true) -> styleClose
            tag.equals("script", ignoreCase = true) -> scriptClose
            else -> null
        }
    }
}
