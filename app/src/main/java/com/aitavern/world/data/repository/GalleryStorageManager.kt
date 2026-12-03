package com.aitavern.world.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.aitavern.world.data.entity.GalleryImageEntity
import com.aitavern.world.data.entity.GallerySource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

internal data class StoredGalleryImage(val hash: String, val mime: String, val width: Int, val height: Int,
    val size: Long, val original: String, val thumbnail: String?)

@Singleton
class GalleryStorageManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val root = File(context.filesDir, "gallery")
    private val http = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).followSslRedirects(false).build()

    internal suspend fun import(uri: Uri) = withContext(Dispatchers.IO) {
        (context.contentResolver.openInputStream(uri) ?: error("无法读取图片")).use(::store)
    }

    internal suspend fun cache(url: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url.trim()).build()
        require(request.url.isHttps && request.url.username.isEmpty() && request.url.password.isEmpty()) { "请输入 HTTPS 图片地址" }
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "图片下载失败（${response.code}）" }
            val body = requireNotNull(response.body) { "图片地址没有返回内容" }
            require(body.contentLength() <= MAX_BYTES) { "单张图片最大 32 MB" }
            body.byteStream().use(::store)
        }
    }

    internal fun store(input: InputStream): StoredGalleryImage {
        val originals = File(root, "originals").apply { mkdirs() }
        val pending = File.createTempFile("gallery-", ".part", originals)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            var size = 0L
            pending.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    size += count
                    require(size <= MAX_BYTES) { "单张图片最大 32 MB" }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(pending.path, bounds)
            val mime = requireNotNull(bounds.outMimeType) { "无法识别图片格式" }
            val extension = requireNotNull(extensions[mime]) { "支持 PNG、JPEG、GIF 和 WebP" }
            require(bounds.outWidth in 1..24000 && bounds.outHeight in 1..24000) { "图片尺寸超出支持范围" }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val original = File(originals, "$hash.$extension")
            if (!original.exists()) check(pending.renameTo(original) || original.exists()) { "无法保存图片" }
            val thumbnail = runCatching { thumbnail(original, hash, bounds.outWidth, bounds.outHeight) }.getOrNull()
            return StoredGalleryImage(hash, mime, bounds.outWidth, bounds.outHeight, size,
                "originals/${original.name}", thumbnail)
        } finally { pending.delete() }
    }

    fun open(image: GalleryImageEntity, thumbnail: Boolean = false): InputStream {
        if (image.sourceType == GallerySource.BUILTIN_ASSET.name) return context.assets.open("gallery/${image.originalPath}")
        val requested = image.thumbnailPath?.takeIf { thumbnail }?.let(::resolve)?.takeIf(File::isFile)
        return (requested ?: resolve(image.originalPath)).inputStream()
    }

    fun localFile(image: GalleryImageEntity): File? = image.takeUnless { it.sourceType == GallerySource.BUILTIN_ASSET.name }
        ?.let { resolve(it.originalPath) }

    internal fun remove(image: GalleryImageEntity) {
        if (image.sourceType == GallerySource.BUILTIN_ASSET.name) return
        removeFile(image.originalPath, image.thumbnailPath)
    }

    internal fun removeFile(original: String, thumbnail: String?) {
        for (path in listOfNotNull(original, thumbnail)) {
            val file = resolve(path)
            check(!file.exists() || file.delete()) { "图库中有文件未能清理" }
        }
    }

    private fun resolve(path: String): File = File(root, path).canonicalFile.also {
        require(it.path.startsWith(root.canonicalPath + File.separator)) { "图库图片路径无效" }
    }

    private fun thumbnail(original: File, hash: String, width: Int, height: Int): String? {
        val directory = File(root, "thumbs").apply { mkdirs() }
        val thumb = File(directory, "$hash.png")
        if (thumb.isFile) return "thumbs/${thumb.name}"
        val limit = 480
        val largest = maxOf(width, height)
        var sample = 1
        while (largest / (sample * 2) >= limit) sample *= 2
        val bitmap = BitmapFactory.decodeFile(original.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = minOf(1f, limit.toFloat() / maxOf(bitmap.width, bitmap.height))
        val resized = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt().coerceAtLeast(1),
            (bitmap.height * scale).roundToInt().coerceAtLeast(1), true)
        val pending = File.createTempFile("thumb-", ".part", directory)
        return try {
            pending.outputStream().use { check(resized.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            if (pending.renameTo(thumb) || thumb.isFile) "thumbs/${thumb.name}" else null
        } finally {
            pending.delete()
            if (resized !== bitmap) resized.recycle()
            bitmap.recycle()
        }
    }

    private companion object {
        const val MAX_BYTES = 32L * 1024 * 1024
        val extensions = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp", "image/gif" to "gif")
    }
}
