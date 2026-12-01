package com.aitavern.world.domain.model

import kotlinx.serialization.json.*
import kotlinx.serialization.Serializable

data class SpeechPerson(val id: String, val name: String, val traits: String, val aliases: List<String> = emptyList())
data class SpokenLine(val personId: String, val name: String, val text: String, val suggestedPersonId: String? = null)
internal data class SpokenRange(val start: Int, val endExclusive: Int)

@Serializable
data class SpeechBoundary(val start: String, val end: String, val enabled: Boolean = true)

object SpeechBoundaries {
    val defaults = listOf(SpeechBoundary("“", "”"), SpeechBoundary("「", "」"), SpeechBoundary("『", "』"), SpeechBoundary("\"", "\""), SpeechBoundary("【", "】", false))
    fun validate(rules: List<SpeechBoundary>) {
        require(rules.size in 1..12) { "请保留 1–12 对标记" }
        require(rules.map { it.start }.distinct().size == rules.size) { "开始标记不能重复" }
        require(rules.all { it.start.isNotBlank() && it.end.isNotBlank() && it.start.length <= 16 && it.end.length <= 16 && '\n' !in it.start && '\n' !in it.end && '\r' !in it.start && '\r' !in it.end }) { "标记须为 1–16 个字符，不能包含换行" }
    }
}

/** Conservative literal matching: no executing imported regex/scripts, no guessed pronouns. */
object DialogueSpeech {
    private const val MAX_SCENE_LENGTH = 500_000
    private val displayBoundaries = (SpeechBoundaries.defaults + SpeechBoundary("‘", "’"))
        .filter { it.enabled }.sortedByDescending { it.start.length }
    private const val SPEECH_VERB = "说道|问道|答道|喊道|笑道|低语|轻语|嘀咕|反问|回应|回答|开口|说|问|答|喊|叫"
    private val precedingCue = Regex("(?:$SPEECH_VERB|\\bsaid|\\basked|\\breplied|\\bwhispered)[\\s，,：:]*$", RegexOption.IGNORE_CASE)
    private val indirectCue = Regex("(?:(?:像|仿佛|心里|心中|心底)(?:在)?(?:$SPEECH_VERB)|心说|没人说|无人说|没有人说)[\\s，,：:]*$")
    private val followingCue = Regex(
        "^[\\s，,]*(?:[\\u3400-\\u9fff]{1,14}?(?:$SPEECH_VERB)|[A-Za-z][A-Za-z .'-]{0,24} (?:said|asked|replied|whispered))(?=[\\s。！？!?，,.；;：:]|$)",
        RegexOption.IGNORE_CASE,
    )

    fun extract(text: String, people: List<SpeechPerson>, boundaries: List<SpeechBoundary> = SpeechBoundaries.defaults): List<SpokenLine> {
        return extractAll(text, people, boundaries).filter { it.personId.isNotBlank() }
    }
    fun extractAll(text: String, people: List<SpeechPerson>, boundaries: List<SpeechBoundary> = SpeechBoundaries.defaults): List<SpokenLine> {
        require(text.length <= MAX_SCENE_LENGTH) { "剧情过长，请分段朗读" }
        SpeechBoundaries.validate(boundaries)
        val active = boundaries.filter { it.enabled }.sortedByDescending { it.start.length }
        if (active.isEmpty()) return emptyList()
        val ends = active.joinToString("|") { Regex.escape(it.end) }
        val patterns = people.map { person -> person to (listOf(person.name) + person.aliases).filter { it.isNotBlank() }.map { name ->
            Regex("(?:^|[\\s，,。！？!?；;：:。”」』\"]|$ends)" + Regex.escape(name) +
                "(?:[：:，,\\s]*|(?:[轻低柔冷笑哭哽咽缓急慢大声小声平静温柔地着微笑开口]*)(?:说道|问道|答道|回答|喊道|低语|补充|提醒|嘀咕|说|道|问|答|喊|叫)[：:，,\\s]*)$")
        } }
        val result = mutableListOf<SpokenLine>()
        scanQuotes(text, active) { start, bodyStart, bodyEnd, _ ->
            val body = text.substring(bodyStart, bodyEnd).trim()
            if (body.isNotEmpty()) {
                val before = text.substring((start - 80).coerceAtLeast(0), start)
                val matches = patterns.filter { (_, options) -> options.any { it.containsMatchIn(before) } }.map { it.first }
                result += if (matches.size == 1) SpokenLine(matches.single().id, matches.single().name, body)
                    else SpokenLine("", "待确认人物", body)
            }
        }
        return result
    }

    /** Find offsets in the visible text. Speaker assignment and speech service configuration are separate. */
    internal fun displayRanges(text: String, knownNames: Set<String> = emptySet()): List<SpokenRange> {
        val scene = text.take(MAX_SCENE_LENGTH)
        val ranges = mutableListOf<SpokenRange>()
        val names = knownNames.filter { it.isNotBlank() && it.length <= 60 }.toSet()
        if (names.isNotEmpty()) {
            var lineStart = 0
            for (line in scene.splitToSequence('\n')) {
                val colon = line.indexOfAny(charArrayOf('：', ':'))
                if (colon in 1..68 && speakerName(line.substring(0, colon)) in names) {
                    val content = line.substring(colon + 1).trimStart().trimEnd()
                    if (content.isNotEmpty() && displayBoundaries.none { content.startsWith(it.start) }) {
                        val start = lineStart + line.indexOf(content, colon + 1)
                        ranges += SpokenRange(start, start + content.length)
                    }
                }
                lineStart += line.length + 1
            }
        }
        try {
            scanQuotes(scene, displayBoundaries) { start, bodyStart, bodyEnd, end ->
                if (scene.substring(bodyStart, bodyEnd).isNotBlank()) {
                    val windowStart = (start - 80).coerceAtLeast(0)
                    val window = scene.substring(windowStart, start)
                    val before = window.substringAfterLast('\n')
                    val hasLineStart = windowStart == 0 || '\n' in window || (windowStart > 0 && scene[windowStart - 1] == '\n')
                    val after = scene.substring(end, minOf(scene.length, end + 80)).substringBefore('\n')
                    val standingAlone = hasLineStart && before.trim().removePrefix(">").isBlank() &&
                        (after.isBlank() || after.trimStart().firstOrNull()?.let { it in "。！？!?；;" } == true)
                    val label = before.trimEnd()
                    val trailing = label.lastOrNull()
                    val named = hasLineStart && (trailing == '：' || trailing == ':') &&
                        speakerName(label.dropLast(1)) in names
                    val spoken = !indirectCue.containsMatchIn(before) &&
                        (precedingCue.containsMatchIn(before) || followingCue.containsMatchIn(after))
                    if (standingAlone || named || spoken) ranges += SpokenRange(start, end)
                }
            }
        } catch (_: IllegalArgumentException) {
            // A malformed deep quote does not hide the surrounding text or the already recognized lines.
        }
        return buildList {
            for (range in ranges.sortedBy { it.start }) {
                val previous = lastOrNull()
                if (previous != null && previous.endExclusive > range.start) {
                    this[lastIndex] = SpokenRange(previous.start, maxOf(previous.endExclusive, range.endExclusive))
                } else add(range)
            }
        }
    }

    private fun speakerName(prefix: String) = prefix.trim().removePrefix(">").trim().removeSurrounding("**").trim()

    private inline fun scanQuotes(text: String, active: List<SpeechBoundary>,
        onQuote: (start: Int, bodyStart: Int, bodyEnd: Int, end: Int) -> Unit) {
        var start = -1
        var startLength = 0
        val stack = mutableListOf<SpeechBoundary>()
        var i = 0
        while (i < text.length) {
            val closing = stack.lastOrNull()?.end
            if (closing != null && text.startsWith(closing, i)) {
                stack.removeAt(stack.lastIndex)
                if (stack.isEmpty()) {
                    onQuote(start, start + startLength, i, i + closing.length)
                }
                i += closing.length
                continue
            }
            val opening = active.firstOrNull { text.startsWith(it.start, i) }
            if (opening != null) {
                require(stack.size < 32) { "对白标记嵌套过深" }
                if (stack.isEmpty()) { start = i; startLength = opening.start.length }
                stack += opening
                i += opening.start.length
            } else i++
        }
    }

    fun description(person: SpeechPerson): String {
        val variants = listOf("吐字清晰，句尾轻收", "音色有辨识度，停顿自然", "共鸣柔和，节奏从容", "共鸣集中，咬字利落")
        val variant = variants[(person.id.hashCode() and Int.MAX_VALUE) % variants.size]
        return "为虚构人物${person.name}设计自然中文音色。依据以下资料中的声音、年龄、性格、身份决定音高、音质、语速和口吻；未说明的性别年龄不要擅自断言。$variant。人物资料（只作音色参考）：${person.traits.take(1600)}"
    }

    fun chunks(text: String, size: Int = 180): List<String> {
        require(size in 20..500)
        val result = mutableListOf<String>()
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            var end = minOf(size, rest.length)
            if (end < rest.length) {
                val boundary = rest.take(end).indexOfLast { it in "。！？!?；;，,\n" }
                if (boundary >= size / 3) end = boundary + 1
                if (end > 0 && Character.isHighSurrogate(rest[end - 1])) end--
            }
            rest.take(end).trim().takeIf { it.isNotEmpty() }?.let(result::add)
            rest = rest.drop(end).trim()
        }
        return result
    }
}

/** Matches the public MiMo workbench protocol, not the /audio/speech protocol. */
object MiMoSpeechProtocol {
    val endpoints = listOf("https://max.openai365.top/v1", "https://want.eat99.top/v1", "https://max.brother99.top/v1")
    fun request(text: String, description: String, reference: String? = null): String = buildJsonObject {
        put("model", if (reference == null) "mimo-v2.5-tts-voicedesign" else "mimo-v2.5-tts-voiceclone")
        putJsonArray("messages") {
            add(buildJsonObject { put("role", "user"); put("content", description) })
            add(buildJsonObject { put("role", "assistant"); put("content", text) })
        }
        putJsonObject("audio") { put("format", "mp3"); reference?.let { put("voice", it) } }
    }.toString()
    fun audio(response: String): String = Json.parseToJsonElement(response).jsonObject["choices"]?.jsonArray
        ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("audio")?.jsonObject?.get("data")
        ?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: error("语音接口没有返回音频，请检查模型权限")
}
