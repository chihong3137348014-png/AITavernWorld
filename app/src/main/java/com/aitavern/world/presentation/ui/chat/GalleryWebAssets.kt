package com.aitavern.world.presentation.ui.chat

import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.webkit.WebViewAssetLoader
import com.aitavern.world.data.entity.GalleryImageEntity
import com.aitavern.world.data.entity.availableIn
import com.aitavern.world.data.repository.GalleryStorageManager

internal val LocalGalleryWebAssets = staticCompositionLocalOf<GalleryWebAssets?> { null }

internal class GalleryWebAssets(world: String, images: List<GalleryImageEntity>, storage: GalleryStorageManager) {
    private val allowed = images.filter { it.availableIn(world) }.associateBy { it.id }
    private val loader = WebViewAssetLoader.Builder().addPathHandler("/gallery/") { path ->
        val image = allowed[path] ?: return@addPathHandler null
        runCatching { WebResourceResponse(image.mimeType, null, storage.open(image)) }.getOrNull()
    }.build()

    fun respond(url: Uri): WebResourceResponse? = loader.shouldInterceptRequest(url)

    companion object {
        fun isLocal(url: Uri): Boolean = url.scheme == "https" && url.host == "appassets.androidplatform.net" &&
            url.encodedPath.orEmpty().startsWith("/gallery/")

        fun empty() = WebResourceResponse("text/plain", "UTF-8", ByteArray(0).inputStream())
    }
}
