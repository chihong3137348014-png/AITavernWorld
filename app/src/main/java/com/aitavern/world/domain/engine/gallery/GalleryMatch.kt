package com.aitavern.world.domain.engine.gallery

import com.aitavern.world.data.entity.GalleryTarget
import java.security.MessageDigest
import kotlin.random.Random

internal data class GalleryParagraph(val key: String, val index: Int, val block: Int, val text: String)

internal object GalleryParagraphs {
    val boundary = Regex("(?:\\r?\\n[ \\t]*){2,}")

    fun split(blocks: List<String>, complete: Boolean): List<GalleryParagraph> = buildList {
        val occurrences = mutableMapOf<String, Int>()
        for ((block, text) in blocks.withIndex()) {
            var from = 0
            fun addParagraph(to: Int) {
                val paragraph = text.substring(from, to).trim()
                if (paragraph.isNotEmpty()) {
                    val normalized = paragraph.replace("\r\n", "\n")
                    val hash = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray())
                        .take(10).joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    val occurrence = occurrences.getOrDefault(hash, 0)
                    occurrences[hash] = occurrence + 1
                    add(GalleryParagraph("$hash-$occurrence", size, block, paragraph))
                }
            }
            for (match in boundary.findAll(text)) {
                addParagraph(match.range.first)
                from = match.range.last + 1
            }
            if (complete || block < blocks.lastIndex) addParagraph(text.length)
        }
    }

    fun sameLayout(base: List<GalleryParagraph>, displayed: List<GalleryParagraph>): Boolean {
        if (base.size != displayed.size) return false
        val baseByKey = base.associateBy { it.key }
        return displayed.all { row ->
            base[row.index].block == row.block && baseByKey[row.key]?.index.let { it == null || it == row.index }
        }
    }
}

internal enum class IllustrationKind(val label: String) {
    SCENE("场景"), CHARACTER("人物"), ACTION_CG("CG"), FALLBACK_CG("CG"), AI_CALL("AI 配图"),
}

internal data class MatchCandidate(
    val imageId: String, val target: GalleryTarget, val targetId: String?, val tags: Set<String>,
    val keywords: List<String>, val actions: List<String>, val emotions: List<String>,
    val variant: String?, val isDefault: Boolean, val common: Boolean, val priority: Int,
    val subject: String? = null, val inferred: Boolean = false,
)

internal data class GalleryUse(val imageId: String, val kind: IllustrationKind, val targetId: String?)
internal data class ParagraphIllustration(val paragraph: GalleryParagraph, val use: GalleryUse)

internal class GalleryTriggerEngine(
    private val candidates: List<MatchCandidate>,
    private val history: List<GalleryUse>,
    private val style: Set<String>,
    private val importantPeople: Map<String, String>,
    private val worldVariant: Set<String>,
    private val seed: Int,
    private val sceneTags: Map<String, Set<String>> = emptyMap(),
) {
    companion object {
        fun resolveCall(selector: String, entries: List<GalleryCatalogEntry>): String? {
            val matches = entries.mapNotNull { entry ->
                val path = entry.path.removePrefix("公共池/")
                val parts = path.split('/').filter(String::isNotBlank)
                val names = listOf(entry.path, path, "$path/${entry.title}", entry.title) + entry.terms + parts
                val score = when {
                    entry.path.equals(selector, true) || path.equals(selector, true) -> 5
                    entry.title.equals(selector, true) || "$path/${entry.title}".equals(selector, true) -> 4
                    parts.size > 1 && path.endsWith("/$selector", true) -> 3
                    names.any { it.equals(selector, true) } -> 2
                    names.any { it.contains(selector, ignoreCase = true) } && selector.length >= 2 -> 1
                    else -> 0
                }
                entry.id.takeIf { score > 0 }?.let { it to score }
            }
            return matches.maxByOrNull { it.second }?.first
        }
    }

    fun choose(paragraphs: List<GalleryParagraph>, already: Map<String, GalleryUse>, limit: Int): List<ParagraphIllustration> = buildList {
        val recent = ArrayDeque(history.take(8).map(GalleryUse::imageId))
        var scene = history.firstOrNull { it.kind == IllustrationKind.SCENE }?.targetId
        val present = history.takeWhile { it.kind != IllustrationKind.SCENE }
            .filter { it.kind == IllustrationKind.CHARACTER }.mapNotNull { it.targetId }.toMutableSet()
        var remaining = (limit - already.size).coerceAtLeast(0)
        fun remember(use: GalleryUse) {
            recent.addFirst(use.imageId)
            if (recent.size > 8) recent.removeLast()
            if (use.kind == IllustrationKind.SCENE && use.targetId != scene) { scene = use.targetId; present.clear() }
            if (use.kind == IllustrationKind.CHARACTER) use.targetId?.let(present::add)
        }
        for (paragraph in paragraphs) {
            val saved = already[paragraph.key]
            if (saved != null) { remember(saved); continue }
            if (remaining == 0) break
            val text = paragraph.text
            fun contains(words: List<String>) = words.any { it.isNotBlank() && text.contains(it, ignoreCase = true) }
            fun MatchCandidate.targetKey() = targetId ?: keywords.firstOrNull() ?: imageId
            val departed = importantPeople.filterValues { name -> contains(listOf("${name}离开", "${name}退场", "${name}告退")) }.keys
            present.removeAll(departed)
            val context = worldVariant + buildSet {
                if (contains(listOf("雨", "rain"))) add("rain")
                if (contains(listOf("夜", "night"))) add("night")
                if (contains(listOf("雪", "snow"))) add("snow")
                if (contains(listOf("晨", "清早", "morning"))) add("morning")
            }
            val eligible = candidates.filter { candidate -> candidate.subject?.let {
                candidate.targetId !in departed && contains(listOf(it))
            } ?: true }
            val specificCg = eligible.filter { !it.common && (it.keywords.isEmpty() || contains(it.keywords)) &&
                (contains(it.actions) || contains(it.emotions)) }
            val publicCg = eligible.filter { it.common && (contains(it.actions) || contains(it.emotions) ||
                it.target in listOf(GalleryTarget.COMMON_ACTION, GalleryTarget.COMMON_EMOTION) && contains(it.keywords)) }
            val scenery = eligible.filter { !it.common && it.actions.isEmpty() && it.emotions.isEmpty() &&
                (contains(it.keywords) || it.target == GalleryTarget.WORLD && it.targetId != null && it.keywords.isEmpty()) && when (it.target) {
                GalleryTarget.WORLD, GalleryTarget.LOCATION -> it.targetKey() != scene
                GalleryTarget.CHARACTER, GalleryTarget.NPC -> it.targetKey() !in present && it.targetKey() !in departed
                else -> false
            } }
            val newcomer = importantPeople.entries.firstOrNull { (id, name) -> id !in present && id !in departed && contains(listOf(name)) }?.key
            val publicPerson = if (newcomer == null) emptyList() else eligible.filter { it.common &&
                it.target in listOf(GalleryTarget.CHARACTER, GalleryTarget.NPC) && it.actions.isEmpty() && it.emotions.isEmpty() &&
                (it.targetId == null || it.targetId == newcomer) && (it.keywords.isEmpty() || contains(it.keywords)) }
            val groups = listOf(specificCg, publicCg, scenery, publicPerson).map { eligible ->
                val variants = eligible.filter { it.variant?.lowercase() in context }
                val defaults = eligible.filter { it.variant.isNullOrBlank() || it.isDefault }
                val matching = variants.ifEmpty { defaults }
                matching.sortedBy { it.inferred }.distinctBy { it.imageId }
            }
            val group = groups.indexOfFirst { it.isNotEmpty() }
            if (group < 0) continue
            val options = groups[group]
            val available = options.filter { it.imageId !in recent }.ifEmpty {
                options.filter { it.imageId != recent.firstOrNull() }.ifEmpty { options }
            }
            val styleHere = style + scene?.let(sceneTags::get).orEmpty()
            fun weight(option: MatchCandidate) = option.priority.coerceIn(1, 100) * (if (option.inferred) 1 else 2) *
                (1 + (option.tags intersect styleHere).size * 3)
            var target = Random(seed xor paragraph.key.hashCode()).nextInt(available.sumOf(::weight))
            val chosen = available.first { option -> target -= weight(option); target < 0 }
            val use = when (group) {
                0 -> GalleryUse(chosen.imageId, IllustrationKind.ACTION_CG, chosen.targetId)
                1 -> GalleryUse(chosen.imageId, IllustrationKind.FALLBACK_CG, chosen.targetId)
                3 -> GalleryUse(chosen.imageId, IllustrationKind.CHARACTER, newcomer)
                else -> GalleryUse(chosen.imageId,
                    if (chosen.target in listOf(GalleryTarget.WORLD, GalleryTarget.LOCATION)) IllustrationKind.SCENE else IllustrationKind.CHARACTER,
                    chosen.targetKey())
            }
            add(ParagraphIllustration(paragraph, use))
            remember(use)
            remaining--
        }
    }
}
