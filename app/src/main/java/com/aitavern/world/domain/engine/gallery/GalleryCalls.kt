package com.aitavern.world.domain.engine.gallery

internal object GalleryCalls {
    private val tag = Regex(
        """<illust(?=[\s/>])[^<>]*>|\[\[illust:[^\]\r\n]*]]""",
        RegexOption.IGNORE_CASE,
    )
    private val attribute = Regex("""\s(type|path|id|key)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+?)(?=\s|/?>))""", RegexOption.IGNORE_CASE)
    private val unfinished = Regex("""(?:<illust(?=[\s/]|$)[^<>]*|\[\[illust(?=:|$)[^\]\r\n]*]?)\z""", RegexOption.IGNORE_CASE)

    data class Call(val selector: String, val type: String?, val paragraphStart: Int, val paragraphEnd: Int)
    data class Parsed(val text: String, val calls: List<Call>)

    fun strip(raw: String, streaming: Boolean = false): String = clean(raw, streaming, collect = false).text

    fun parse(raw: String, streaming: Boolean): Parsed = clean(raw, streaming, collect = true)

    private fun clean(raw: String, streaming: Boolean, collect: Boolean): Parsed {
        val text = withoutPartial(raw, streaming)
        val matches = tag.findAll(text).toList()
        if (matches.isEmpty()) return Parsed(text, emptyList())
        val paragraphSource = StringBuilder(text)
        for (match in matches) for (index in match.range) {
            if (text[index] == '\n' || text[index] == '\r') paragraphSource.setCharAt(index, ' ')
        }
        val body = StringBuilder(text.length)
        val calls = mutableListOf<Call>()
        var previousParagraph: Pair<Int, Int>? = null
        var separator = ""
        fun paragraph(chunk: String) {
            val selectors = mutableListOf<Pair<String, String?>>()
            val cleaned = tag.replace(chunk) { match ->
                if (collect) {
                    val token = match.value
                    val attributes = attribute.findAll(token).associate { attr ->
                        attr.groupValues[1].lowercase() to attr.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty()
                    }
                    val selector = if (token.startsWith("[[")) token.substring(9, token.length - 2)
                        else attributes["path"] ?: attributes["key"] ?: attributes["id"]
                    if (!selector.isNullOrBlank() && selector.length <= 3000)
                        selectors.add(selector.trim() to attributes["type"]?.trim()?.lowercase())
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
            previousParagraph?.let { (from, end) -> selectors.forEach { (path, type) -> calls.add(Call(path, type, from, end)) } }
        }
        var from = 0
        for (boundary in GalleryParagraphs.boundary.findAll(paragraphSource)) {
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
