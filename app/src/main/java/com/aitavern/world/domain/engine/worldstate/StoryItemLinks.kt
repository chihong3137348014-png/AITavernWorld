package com.aitavern.world.domain.engine.worldstate

data class ItemTextRange(val start: Int, val end: Int, val key: String)
data class ItemTextLink(val id: String, val name: String)

object StoryItemLinks {
    /** Only owned items; ambiguous names use the separate item buttons instead. Linking never grants anything. */
    fun ranges(text: String, items: List<ItemTextLink>): List<ItemTextRange> {
        val suffix = Regex("[（(][^）)]*[）)]$")
        val names = items.distinctBy { it.id }.flatMap { item ->
            listOf(item.name, item.name.replace(suffix, "").trim()).distinct().filter(String::isNotBlank).map { it to item.id }
        }.groupBy({ it.first }, { it.second }).filterValues { it.distinct().size == 1 }.mapValues { it.value.first() }
        if (names.isEmpty()) return emptyList()
        val expression = names.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        return Regex(expression).findAll(text).take(512).map { match ->
            ItemTextRange(match.range.first, match.range.last + 1, names.getValue(match.value))
        }.toList()
    }
}
