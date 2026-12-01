package com.aitavern.world.domain.engine.gallery

import com.aitavern.world.data.entity.GalleryAssetType
import com.aitavern.world.data.entity.GalleryCategoryEntity

internal data class GalleryMetadata(val subject: String?, val actions: List<String>, val context: List<String>)

internal fun galleryMetadata(path: List<GalleryCategoryEntity>, people: Collection<String> = emptyList()): GalleryMetadata {
    val folders = path.drop(1).map { it.name }
    val first = folders.firstOrNull()
    val type = path.firstOrNull()?.assetType
    val subject = when (type) {
        GalleryAssetType.CHARACTER.name -> first
        GalleryAssetType.CG.name -> first?.takeIf { folders.size >= 2 || people.any { name -> name.equals(it, true) } }
        else -> null
    }
    val context = if (subject == null) folders else folders.drop(1)
    val actions = if (type == GalleryAssetType.CG.name || type == GalleryAssetType.COMMON_POOL.name) context else emptyList()
    return GalleryMetadata(subject, actions, context)
}
