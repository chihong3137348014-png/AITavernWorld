package com.aitavern.world.data.repository

import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Local presentation data, separate from world rules and chat/export schemas. */
@Singleton
class WorldCoverRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val directory = File(context.filesDir, "world-covers")
    private val preferences = context.getSharedPreferences("world-covers", Context.MODE_PRIVATE)
    private val backgroundPreferences = context.getSharedPreferences("world-cover-opacity", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val ownedName = Regex("[a-f0-9]{64}-[a-f0-9-]{36}\\.jpg")
    private val _covers = MutableStateFlow(readCovers())
    val covers = _covers.asStateFlow()
    private val _backgroundOpacities = MutableStateFlow(backgroundPreferences.all.mapNotNull { (key, value) ->
        (value as? Float)?.takeIf { it.isFinite() && it in 0f..1f }?.let { key to it }
    }.toMap())
    val backgroundOpacities = _backgroundOpacities.asStateFlow()

    suspend fun setBackgroundOpacity(worldId: String, opacity: Float) = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(worldId.isNotBlank() && opacity.isFinite() && opacity in 0f..1f) { "封面透明度无效" }
            check(backgroundPreferences.edit().putFloat(worldId, opacity).commit()) { "无法保存封面透明度" }
            _backgroundOpacities.value = _backgroundOpacities.value + (worldId to opacity)
        }
    }
    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock { _covers.value = readCovers() } }

    private fun ownedFile(name: String): File? = name.takeIf { ownedName.matches(it) }?.let { File(directory, it) }
    private fun readCovers(): Map<String, String> = preferences.all.mapNotNull { (world, value) ->
        (value as? String)?.let(::ownedFile)?.takeIf { it.isFile }?.let { world to it.absolutePath }
    }.toMap()

    suspend fun setCover(worldId: String, uri: Uri) = withNewCover(worldId, uri) { target ->
        val previous = preferences.getString(worldId, null)?.let(::ownedFile)
        check(preferences.edit().putString(worldId, target.name).commit()) { "无法保存封面设置" }
        _covers.value = readCovers()
        previous?.delete()
    }

    suspend fun setCharacterCover(id: String, uri: Uri, persist: suspend (String) -> String?) =
        setCharacterGalleryCover(id, { context.contentResolver.openInputStream(uri) }, persist)

    suspend fun setCharacterGalleryCover(id: String, load: () -> InputStream?, persist: suspend (String) -> String?) =
        withNewCover("character:$id", load) { target -> deleteCharacterCoverFile(id, persist(target.absolutePath)) }

    suspend fun removeCharacterCover(id: String, persist: suspend () -> String?) = withContext(Dispatchers.IO) {
        mutex.withLock { withContext(NonCancellable) { deleteCharacterCoverFile(id, persist()) } }
    }

    private fun coverPrefix(key: String) =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun deleteCharacterCoverFile(id: String, path: String?) {
        if (path == null) return
        val file = File(path)
        if (file.parentFile == directory && file.name.startsWith(coverPrefix("character:$id")) && ownedName.matches(file.name))
            file.delete()
    }

    private suspend fun withNewCover(key: String, uri: Uri, commit: suspend (File) -> Unit) =
        withNewCover(key, { context.contentResolver.openInputStream(uri) }, commit)

    private suspend fun withNewCover(key: String, load: () -> InputStream?, commit: suspend (File) -> Unit) = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(key.isNotBlank()) { "这张卡已不存在" }
            check(directory.isDirectory || directory.mkdirs()) { "无法保存封面" }
            val raw = File.createTempFile("world-cover-", ".input", context.cacheDir)
            val target = File(directory, "${coverPrefix(key)}-${UUID.randomUUID()}.jpg")
            var committed = false
            try {
                load()?.use { input ->
                    raw.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 32L * 1024 * 1024) { "图片超过32MB，请选择较小的图片" }
                            output.write(buffer, 0, count)
                        }
                    }
                } ?: error("无法读取选中的图片")
                writeNormalized(raw, target)
                coroutineContext.ensureActive()
                withContext(NonCancellable) {
                    commit(target)
                    committed = true
                }
            } finally {
                raw.delete()
                if (!committed) target.delete()
            }
        }
    }

    suspend fun removeCover(worldId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = preferences.getString(worldId, null)?.let(::ownedFile)
            check(preferences.edit().remove(worldId).commit()) { "无法移除封面设置" }
            _covers.value = readCovers()
            previous?.delete()
        }
    }

    private fun writeNormalized(raw: File, target: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取这张图片，请换一张图片" }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2
        }
        val decoded = BitmapFactory.decodeFile(raw.path, options) ?: error("图片内容无法解码")
        var oriented = decoded
        var opaque: Bitmap? = null
        try {
            val orientation = runCatching { ExifInterface(raw.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
            val matrix = Matrix().apply { when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(270f); postScale(-1f, 1f) }
                8 -> setRotate(270f)
            } }
            if (!matrix.isIdentity) oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            val ready = Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
            opaque = ready
            Canvas(ready).apply { drawColor(Color.rgb(247, 243, 235)); drawBitmap(oriented, 0f, 0f, null) }
            target.outputStream().use { check(ready.compress(Bitmap.CompressFormat.JPEG, 90, it)) { "图片保存失败" } }
        } finally {
            opaque?.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
        }
    }
}
