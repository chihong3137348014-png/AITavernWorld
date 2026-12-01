package com.aitavern.world.presentation.ui.chat

internal object StoryChoices {
    private val marked = Regex("""(?is)<(choices|options|branches)>\s*(.*?)\s*</\1>""")
    private val heading = Regex("""(?m)^[ \t]*(?:#{1,6}[ \t]*)?(?:\*\*)?(?:剧情选项|行动选项|可选行动|你的选择|选项)(?:\*\*)?[：:]?(?:\*\*)?[ \t]*\r?\n""")
    private val optionTag = Regex("""(?is)<option>\s*([^<>]+?)\s*</option>""")
    private val numbered = Regex("""^\s*(?:[-*]\s+|(?:[0-9]{1,2}|[A-Ha-h一二三四五六七八])[.、)）．：:]\s*)\s*(.+?)\s*$""")

    fun split(text: String): List<ReplyPart> = buildList {
        var copied = 0
        for (block in marked.findAll(text)) {
            val body = block.groupValues[2]
            val tags = optionTag.findAll(body).map { it.groupValues[1].trim() }.toList()
            val lines = body.lineSequence().filter { it.isNotBlank() }.map { numbered.matchEntire(it)?.groupValues?.get(1) }.toList()
            val choices = if (tags.isNotEmpty()) tags else lines.filterNotNull().takeIf { it.size == lines.size }.orEmpty()
            if (!valid(choices)) continue
            appendHeadings(text.substring(copied, block.range.first), this)
            add(ReplyPart.Choices(choices))
            copied = block.range.last + 1
        }
        appendHeadings(text.substring(copied), this)
    }

    private fun appendHeadings(text: String, result: MutableList<ReplyPart>) {
        var copied = 0
        for (marker in heading.findAll(text)) {
            if (marker.range.first < copied) continue
            val start = marker.range.last + 1
            var end = start
            val choices = mutableListOf<String>()
            for (line in text.substring(start).splitToSequence('\n')) {
                if (choices.isEmpty() && line.isBlank()) {
                    end = (end + line.length + 1).coerceAtMost(text.length)
                    continue
                }
                val choice = numbered.matchEntire(line.removeSuffix("\r"))?.groupValues?.get(1) ?: break
                choices.add(choice)
                end = (end + line.length + 1).coerceAtMost(text.length)
                if (choices.size > 8) break
            }
            if (!valid(choices)) continue
            if (marker.range.first > copied) result.add(ReplyPart.Text(text.substring(copied, marker.range.first)))
            result.add(ReplyPart.Choices(choices))
            copied = end
        }
        if (copied < text.length) result.add(ReplyPart.Text(text.substring(copied)))
    }

    private fun valid(choices: List<String>) = choices.size in 2..8 &&
        choices.all { it.isNotBlank() && it.length <= 800 } && choices.toSet().size == choices.size
}
