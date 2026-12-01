package com.aitavern.world.presentation.ui.chat

/** Recover a detached theme stylesheet before passing the card to its own document. */
internal data class CardStylePrefix(val html: String, val end: Int) {
    companion object {
        private val selector = Regex("""(?:[.#:][\w-]|[a-zA-Z][\w-]*(?=[\s.{:\[#>,+~])|@(?:media|supports|keyframes|font-face|layer)\b|\[[^]\r\n]+])[^{}\r\n<]{0,400}\{""")
        private val declaration = Regex("""(?:--[\w-]+|color-scheme)\s*:""")
        private val close = Regex("""</style\s*>""", RegexOption.IGNORE_CASE)

        fun read(text: String, from: Int): CardStylePrefix? {
            val first = afterSpaces(text, from)
            if (!text.regionMatches(first, ":root", 0, 5, ignoreCase = true)) return null
            val limit = minOf(text.length, first + 64_000)
            var end = first
            while (end < limit) {
                val start = afterSpaces(text, end)
                val rule = selector.matchAt(text, start) ?: break
                val body = rule.range.last + 1
                val blockEnd = blockEnd(text, body, limit) ?: break
                if (end == first && !declaration.containsMatchIn(text.substring(body, blockEnd))) return null
                end = blockEnd
            }
            if (end == first) return null
            val css = text.substring(from, end)
            if (close.containsMatchIn(css)) return null
            val consumed = close.matchAt(text, afterSpaces(text, end))?.range?.last?.plus(1) ?: end
            return CardStylePrefix("<style>$css</style>", consumed)
        }

        private fun afterSpaces(text: String, from: Int): Int {
            var index = from
            while (index < text.length) {
                if (text[index].isWhitespace()) index++
                else if (text.startsWith("/*", index)) {
                    val end = text.indexOf("*/", index + 2)
                    if (end < 0) return index
                    index = end + 2
                } else break
            }
            return index
        }

        private fun blockEnd(text: String, start: Int, limit: Int): Int? {
            var depth = 1
            var quote = ' '
            var index = start
            while (index < limit) {
                val char = text[index++]
                when {
                    char == '\\' -> index++
                    quote != ' ' -> if (char == quote) quote = ' '
                    char == '\'' || char == '"' -> quote = char
                    char == '/' && index < limit && text[index] == '*' -> {
                        val end = text.indexOf("*/", index + 1)
                        if (end < 0 || end + 2 > limit) return null
                        index = end + 2
                    }
                    char == '{' -> depth++
                    char == '}' -> if (--depth == 0) return index
                }
            }
            return null
        }
    }
}
