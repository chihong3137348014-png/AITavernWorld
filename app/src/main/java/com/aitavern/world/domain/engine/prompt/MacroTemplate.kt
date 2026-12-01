package com.aitavern.world.domain.engine.prompt

/** Splits the source before evaluation so a value can never introduce new syntax. */
internal class MacroTemplate(val text: String) {
    val tags: List<MacroTag> = readTags()
    val closing: Map<Int, MacroTag> by lazy { buildClosing() }

    private fun buildClosing(): Map<Int, MacroTag> = buildMap {
        val opened = mutableMapOf<String, ArrayDeque<MacroTag>>()
        for (tag in tags) {
            if (tag.close) {
                opened[tag.name]?.removeLastOrNull()?.let { put(it.start, tag) }
            } else if (tag.canOpenScope()) {
                opened.getOrPut(tag.name) { ArrayDeque() }.addLast(tag)
            }
        }
    }

    fun elseTag(): MacroTag? {
        var cursor = 0
        for (tag in tags) {
            if (tag.start < cursor) continue
            if (tag.name == "else" && !tag.close && tag.argument.isBlank()) return tag
            cursor = closing[tag.start]?.end ?: tag.end
        }
        return null
    }

    fun split(separator: String, includeScopes: Boolean = true): List<String> {
        val parts = mutableListOf<String>()
        val tagPositions = tags.associateBy { it.start }
        var start = 0
        var i = 0
        while (i < text.length) {
            val nested = tagPositions[i]
            when {
                nested != null -> i = if (includeScopes) closing[i]?.end ?: nested.end else nested.end
                text[i] == '\\' && i + 1 < text.length -> i += 2
                text.startsWith(separator, i) -> {
                    parts.add(text.substring(start, i))
                    i += separator.length
                    start = i
                }
                else -> i++
            }
        }
        parts.add(text.substring(start))
        return parts
    }

    private fun readTags(): List<MacroTag> {
        val ranges = mutableListOf<IntRange>()
        val opened = ArrayDeque<Int>()
        val objectDepth = ArrayDeque<Int>()
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '\\' && i + 1 < text.length && text[i + 1] in "\\{}|,:" -> i += 2
                text.startsWith("{{", i) -> {
                    opened.addLast(i)
                    objectDepth.addLast(0)
                    i += 2
                }
                text[i] == '{' && opened.isNotEmpty() -> {
                    objectDepth.addLast(objectDepth.removeLast() + 1)
                    i++
                }
                text[i] == '}' && objectDepth.lastOrNull()?.let { it > 0 } == true &&
                    (!text.startsWith("}}", i) || text.startsWith("}}}", i)) -> {
                    objectDepth.addLast(objectDepth.removeLast() - 1)
                    i++
                }
                text.startsWith("}}", i) && opened.isNotEmpty() -> {
                    objectDepth.removeLast()
                    val start = opened.removeLast()
                    i += 2
                    ranges += start until i
                }
                else -> i++
            }
        }
        val tags = mutableListOf<MacroTag>()
        var cursor = 0
        for (range in ranges.sortedBy { it.first }) {
            if (range.first < cursor) continue
            cursor = range.last + 1
            tags += MacroTag(range.first, cursor, text.substring(range.first, cursor))
        }
        return tags
    }
}

internal class MacroTag(val start: Int, val end: Int, val raw: String) {
    private val inner = raw.substring(2, raw.length - 2).trimStart()
    val keepWhitespace = inner.startsWith('#')
    val body = inner.removePrefix("#").trimStart()
    val close = body.startsWith('/') && (!body.startsWith("//") || body.startsWith("///"))
    private val call = if (close) body.drop(1).trimStart() else body
    private val nameToken = HEAD.find(call)?.value.orEmpty()
    val name = nameToken.lowercase()
    private val rest = call.drop(nameToken.length)
    val argument = rest.trimStart().removePrefix(if (rest.trimStart().startsWith("::")) "::" else ":")

    fun arguments(includeScopes: Boolean = true): List<String> {
        if (rest.isBlank()) return emptyList()
        val separator = rest.trimStart()
        if (separator.startsWith(':') && !separator.startsWith("::")) return listOf(argument)
        return MacroTemplate(argument).split("::", includeScopes)
    }

    fun canOpenScope(): Boolean = when (name) {
        "if" -> arguments(includeScopes = false).size == 1
        "//", "comment" -> rest.isBlank()
        "setvar", "setglobalvar", "addvar", "addglobalvar", "getvarkey", "getglobalvarkey", "getvarindex",
        "getglobalvarindex", "timediff" -> arguments(includeScopes = false).size < 2
        "setvarkey", "setglobalvarkey", "setvarindex", "setglobalvarindex" -> arguments(includeScopes = false).size < 3
        "random", "pick" -> true
        "trim", "reverse", "getvar", "getglobalvar", "incvar", "incglobalvar", "decvar", "decglobalvar", "hasvar",
        "hasglobalvar", "deletevar", "deleteglobalvar", "varexists", "globalvarexists", "flushvar", "flushglobalvar",
        "roll", "datetimeformat", "time", "space", "newline", "greeting", "charfirstmessage",
        "hasextension", "outlet", "banned" -> rest.isBlank()
        else -> false
    }

    companion object {
        private val HEAD = Regex("^(//|[.$]|[\\p{L}][\\p{L}\\d_-]*)")
    }
}
