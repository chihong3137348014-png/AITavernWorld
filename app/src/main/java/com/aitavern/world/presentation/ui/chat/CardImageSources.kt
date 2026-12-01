package com.aitavern.world.presentation.ui.chat

import android.graphics.Bitmap
import android.util.LruCache
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

internal class CardImageSources(templates: List<String>) {
    private val sources = templates.asSequence().flatMap { source ->
        authoredUrl.findAll(source).mapNotNull { match ->
            val stopsAtInterpolation = match.value.endsWith('$') && source.getOrNull(match.range.last + 1) == '{'
            val value = if (stopsAtInterpolation) match.value.dropLast(1) else match.value
            imageUrl(value.replace("&amp;", "&"))
        }
    }.distinct().take(512).toList()
    private val files = sources.filterNot { it.encodedPath.endsWith('/') }.toSet()
    // Card templates commonly join a directory with either `name` or `/name`.
    private val directories = sources.filter { it.encodedPath != "/" && it.query == null &&
        (it.encodedPath.endsWith('/') || '.' !in it.pathSegments.last()) }
    private val requested = mutableSetOf<HttpUrl>()

    internal fun allows(url: HttpUrl): Boolean {
        if (url in files) return true
        val filename = url.pathSegments.last()
        if (url.query != null || filename.startsWith('.') || '/' in filename || '\\' in filename ||
            filename.substringAfterLast('.', "").lowercase() !in imageExtensions) return false
        return directories.any { directory ->
            url.host == directory.host && url.encodedPath.substringBeforeLast('/') == directory.encodedPath.trimEnd('/')
        }
    }

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        if (request.isForMainFrame || request.method != "GET") return null
        val url = imageUrl(request.url.toString())?.takeIf(::allows) ?: return null
        val permitted = synchronized(requested) { url in requested || requested.size < 48 && requested.add(url) }
        if (!permitted) return null
        val bytes = cache.get(url) ?: runCatching {
            val image = readCardImage(url) ?: return null
            try {
                val output = ByteArrayOutputStream()
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) return null
                output.toByteArray().also { cache.put(url, it) }
            } finally {
                image.recycle()
            }
        }.getOrNull() ?: return null
        return WebResourceResponse("image/png", null, ByteArrayInputStream(bytes))
    }

    private companion object {
        val authoredUrl = Regex("""https://[^\s"'`<>()\\\[\]{}]+""")
        val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "avif", "bmp")
        val cache = object : LruCache<HttpUrl, ByteArray>(12 * 1024 * 1024) {
            override fun sizeOf(key: HttpUrl, value: ByteArray) = value.size
        }

        fun imageUrl(value: String): HttpUrl? = value.toHttpUrlOrNull()?.takeIf { url ->
            value.length <= 2048 && url.isHttps && url.port == 443 && url.fragment == null &&
                url.username.isEmpty() && url.password.isEmpty() && '.' in url.host
        }
    }
}
