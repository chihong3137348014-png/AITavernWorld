package com.aitavern.world.domain.engine.gallery

import com.aitavern.world.data.entity.GalleryAssetType
import com.aitavern.world.data.entity.GalleryCategoryEntity
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

internal enum class GalleryCallType(val token: String, val assets: GalleryAssetType) {
    BACKGROUND("bg", GalleryAssetType.BACKGROUND),
    CHARACTER("char", GalleryAssetType.CHARACTER),
    CG("cg", GalleryAssetType.CG);

    val label get() = assets.libraryLabel

    companion object {
        fun fromFolder(folder: GalleryCategoryEntity?) = entries.firstOrNull { it.assets.name == folder?.assetType }
        fun fromToken(token: String) = entries.firstOrNull { it.token == token }
    }
}

internal data class GalleryRoute(val type: GalleryCallType, val folders: List<String>) {
    val path get() = folders.joinToString("/").ifEmpty { "." }
    val promptLine get() = "- " + type.label + " (" + type.token + "): " + JsonPrimitive(path)
}

internal class GalleryCatalog(private val pools: Map<GalleryRoute, List<String>>) {
    fun routes(query: String): List<GalleryRoute> = pools.keys
        .sortedWith(compareByDescending<GalleryRoute> { route ->
            route.folders.count { it.length >= 2 && query.contains(it, ignoreCase = true) }
        }.thenByDescending { it.folders.size }.thenBy { it.type }.thenBy { it.path })

    fun resolve(call: GalleryCalls.Call, offered: Set<GalleryRoute>, available: Set<String>): Pair<GalleryCallType, List<String>>? {
        val segments = call.selector.split('/', '／').map(String::trim)
        if (segments.any(String::isEmpty)) return null
        fun candidates(route: GalleryRoute) = pools.getValue(route).filter { it in available }
        if (call.type == null) {
            val choices = offered.filter { route ->
                route.folders.equalsPath(segments) || route.folders.lastOrNull().equals(call.selector, ignoreCase = true)
            }
            val chosen = choices.singleOrNull() ?: return null
            return chosen.type to candidates(chosen)
        }
        val type = GalleryCallType.fromToken(call.type) ?: return null
        val asked = if (segments == listOf(".")) emptyList() else segments
        val eligible = offered.filter { it.type == type }
        for (depth in asked.size downTo (if (asked.isEmpty()) 0 else 1)) {
            val prefix = asked.take(depth)
            val direct = eligible.filter { it.folders.equalsPath(prefix) }.flatMap(::candidates).distinct()
            if (direct.isNotEmpty()) return type to direct
            val descendants = eligible.filter { it.folders.size > depth && it.folders.take(depth).equalsPath(prefix) }
                .flatMap(::candidates).distinct()
            if (descendants.isNotEmpty()) return type to descendants
        }
        return null
    }

    private fun List<String>.equalsPath(other: List<String>) =
        size == other.size && indices.all { this[it].equals(other[it], ignoreCase = true) }
}

internal class GalleryRotation(history: List<String>, private val random: Random, private val fingerprints: Map<String, String> = emptyMap()) {
    private val lastUse = mutableMapOf<String, Long>()
    private var next = 0L

    private fun key(id: String) = fingerprints[id] ?: id

    init { history.asReversed().forEach { lastUse[key(it)] = next++ } }

    fun draw(candidates: List<String>): String? {
        val distinct = candidates.distinctBy(::key)
        val fresh = distinct.filterNot { key(it) in lastUse }
        val chosen = fresh.sorted().randomOrNull(random) ?: distinct.minByOrNull { lastUse.getValue(key(it)) }
        chosen?.let { lastUse[key(it)] = next++ }
        return chosen
    }
}

internal fun galleryPathSegment(name: String): String = name.trim().replace(Regex("\\s+"), " ")
    .replace('/', '∕').replace('／', '∕').replace('"', '”').replace('<', '‹').replace('>', '›')
    .take(80).let { if (it == ".") "．" else it }
