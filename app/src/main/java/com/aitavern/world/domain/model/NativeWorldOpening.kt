package com.aitavern.world.domain.model

/** World creation stores the native opening in the final section of the description. */
internal object NativeWorldOpening {
    const val HEADING = "故事起点"
    private val start = Regex("""(?:^|\r?\n\r?\n)$HEADING\r?\n""")

    fun opening(description: String): String =
        start.find(description)?.let { description.substring(it.range.last + 1).trim() }.orEmpty()

    fun background(description: String): String =
        start.find(description)?.let { description.substring(0, it.range.first).trimEnd() } ?: description
}
