package com.aitavern.world.domain.engine.gallery

import kotlinx.serialization.json.JsonPrimitive

internal data class GalleryCatalogEntry(
    val id: String, val path: String, val title: String, val terms: List<String>, val exclusive: Boolean,
) {
    fun promptLine(number: Int): String {
        fun field(value: String, limit: Int) = JsonPrimitive(value.replace(Regex("\\s+"), " ").trim().take(limit))
        val description = (listOf(title) + terms).filter(String::isNotBlank).distinct().joinToString(", ")
        return "- id=\"$number\" | 路径=${field(path, 84)} | 说明=${field(description, 96)}"
    }
}

internal object GalleryCalls {
    const val CATALOG_LIMIT = 48
    const val CALL_LIMIT = 2
    private val tag = Regex(
        """<illust(?=[\s/>])(?:"[^"<>\r\n]*"|'[^'<>\r\n]*'|[^"'<>\r\n]++)*+>|\[\[illust:[^\]\r\n]*]]""",
        RegexOption.IGNORE_CASE,
    )
    private val attribute = Regex("""\s(?:id|key)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+?)(?=\s|/?>))""", RegexOption.IGNORE_CASE)
    private val unfinished = Regex("""(?:<illust(?=[\s/]|$)[^<>\r\n]*|\[\[illust(?=:|$)[^\]\r\n]*]?)\z""", RegexOption.IGNORE_CASE)

    data class Call(val selector: String, val paragraphStart: Int, val paragraphEnd: Int)
    data class Parsed(val text: String, val calls: List<Call>)

    fun strip(raw: String, streaming: Boolean = false): String = clean(raw, streaming, collect = false).text

    fun parse(raw: String, streaming: Boolean): Parsed = clean(raw, streaming, collect = true)

    private fun clean(raw: String, streaming: Boolean, collect: Boolean): Parsed {
        val text = withoutPartial(raw, streaming)
        if (!tag.containsMatchIn(text)) return Parsed(text, emptyList())
        val body = StringBuilder(text.length)
        val calls = mutableListOf<Call>()
        var previousParagraph: Pair<Int, Int>? = null
        var separator = ""
        fun paragraph(chunk: String) {
            val selectors = mutableListOf<String>()
            val cleaned = tag.replace(chunk) { match ->
                if (collect) {
                    val token = match.value
                    val selector = if (token.startsWith("[[")) token.substring(9, token.length - 2)
                        else attribute.find(token)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
                    if (!selector.isNullOrBlank() && selector.length <= 240) selectors.add(selector.trim())
                }
                ""
            }
            if (cleaned.isNotBlank() || cleaned == chunk) {
                body.append(separator)
                val start = body.length
                body.append(cleaned)
                if (cleaned.isNotBlank()) previousParagraph = start to body.length
                separator = ""
            }
            previousParagraph?.let { (from, end) -> selectors.forEach { calls.add(Call(it, from, end)) } }
        }
        var from = 0
        for (boundary in GalleryParagraphs.boundary.findAll(text)) {
            paragraph(text.substring(from, boundary.range.first))
            if (separator.isEmpty()) separator = boundary.value
            from = boundary.range.last + 1
        }
        paragraph(text.substring(from))
        return Parsed(body.toString(), calls)
    }

    private fun withoutPartial(raw: String, streaming: Boolean): String {
        unfinished.find(raw)?.let { return raw.substring(0, it.range.first) }
        if (streaming) for (opening in listOf("<illust", "[[illust:")) {
            for (size in minOf(raw.length, opening.length - 1) downTo 1) {
                if (raw.regionMatches(raw.length - size, opening, 0, size, ignoreCase = true)) return raw.dropLast(size)
            }
        }
        return raw
    }
}
