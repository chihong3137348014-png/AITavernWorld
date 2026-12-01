package com.aitavern.world.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.importexport.UniversalImportDetector
import com.aitavern.world.data.importexport.sillytavern.STCardReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GalleryRepository @Inject constructor(
    private val database: AppDatabase,
    val storage: GalleryStorageManager,
    @ApplicationContext private val context: Context,
    private val installer: BuiltInGalleryInstaller = BuiltInGalleryInstaller(database, context),
) {
    private val dao = database.galleryDao()
    private val fileMutation = Mutex()
    val categories = dao.observeCategories()
    val images = dao.observeImages()
    val tags = dao.observeTags()
    val imageTags = dao.observeImageTags()
    val bindings = dao.observeBindings()
    val unlocks = dao.observeUnlocks()

    suspend fun ensureBuiltIns() = installer.install()

    suspend fun importImage(uri: Uri, categoryId: String, world: String? = null, filenameTriggers: Boolean = false,
        publicPool: Boolean = false): GalleryImageEntity =
        fileMutation.withLock {
            ensureBuiltIns()
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull() ?: uri.path?.takeIf { uri.scheme == "file" }?.let { File(it).name }
            }.orEmpty().substringBeforeLast('.').ifBlank { "导入图片" }
            val image = saveStored(storage.import(uri), name, categoryId, world, GallerySource.LOCAL_COPY, publicPool)
            if (filenameTriggers) addFilenameBinding(image, name)
            image
        }

    suspend fun importDirectory(treeUri: Uri, categoryId: String, world: String?, publicPool: Boolean = false): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val document = DocumentsContract.getTreeDocumentId(treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, document)
        val uris = context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
            buildList {
                while (size < 300 && cursor.moveToNext()) if (cursor.getString(1).orEmpty().startsWith("image/"))
                    add(DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0)))
            }
        }.orEmpty()
        var failed = 0
        for (uri in uris) try { importImage(uri, categoryId, world, filenameTriggers = true, publicPool = publicPool) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { failed++ }
        (uris.size - failed) to failed
    }

    suspend fun importUrl(url: String, categoryId: String, world: String?, publicPool: Boolean = false): GalleryImageEntity = fileMutation.withLock {
        ensureBuiltIns()
        val name = url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').ifBlank { "网络图片" }
        saveStored(storage.cache(url), name, categoryId, world, GallerySource.REMOTE_CACHE, publicPool)
    }

    suspend fun importZip(uri: Uri, categoryId: String, world: String?, publicPool: Boolean = false): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val temp = File.createTempFile("gallery-zip-", ".zip", context.cacheDir)
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取图包" }
            input.use { source -> temp.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    size += count
                    require(size <= 512L * 1024 * 1024) { "图库图包超过 512 MB" }
                    output.write(buffer, 0, count)
                }
            } }
            ZipFile(temp).use { zip ->
                require(zip.getEntry("stardream.json") == null) { "请在设置的「导入数据」中打开星梦备份" }
                val entries = UniversalImportDetector.galleryZipEntries(zip)
                require(entries.sumOf { it.size } <= 1024L * 1024 * 1024) { "图包解压后的图片超过 1 GB" }
                var failures = 0
                for (entry in entries) try {
                    val name = entry.name.substringAfterLast('/').substringBeforeLast('.').take(100).ifBlank { "图包图片" }
                    val image = zip.getInputStream(entry).use { importBytes(it, name, categoryId, world, publicPool) }
                    addFilenameBinding(image, name)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { failures++ }
                (entries.size - failures) to failures
            }
        } finally { temp.delete() }
    }

    suspend fun importCardImages(card: CharacterEntity, cover: Uri?, world: String): Int = withContext(Dispatchers.IO) {
        var count = 0
        suspend fun bind(image: GalleryImageEntity) {
            saveBinding(GalleryBindingEntity(UUID.randomUUID().toString(), image.id, GalleryTarget.CHARACTER.name,
                card.id, null, Json.encodeToString(listOf(card.name)), "[]", "[]", 1, count == 0))
            count++
        }
        if (cover != null) bind(importImage(cover, GalleryAssetType.CHARACTER.name, world))
        for ((name, bytes) in STCardReader.embeddedGalleryImages(card.sourceJson))
            bind(bytes.inputStream().use { importBytes(it, name, GalleryAssetType.CHARACTER.name, world) })
        count
    }

    internal suspend fun importBytes(input: InputStream, title: String, categoryId: String, world: String?,
        publicPool: Boolean = false): GalleryImageEntity =
        fileMutation.withLock {
            ensureBuiltIns()
            val stored = withContext(Dispatchers.IO) { storage.store(input) }
            saveStored(stored, title, categoryId, world, GallerySource.LOCAL_COPY, publicPool)
        }

    private suspend fun saveStored(stored: StoredGalleryImage, title: String, categoryId: String, world: String?,
        source: GallerySource, publicPool: Boolean): GalleryImageEntity {
        val row = GalleryImageEntity(UUID.randomUUID().toString(), world, categoryId, title.take(100), source.name,
            stored.original, stored.thumbnail, stored.hash, stored.mime, stored.width, stored.height, stored.size,
            isCommonFallback = false, isCollectible = true, archived = false, createdAt = System.currentTimeMillis(),
            isInPublicPool = publicPool)
        return try { database.withTransaction {
            require(!publicPool || world == null) { "请从公共池导入共享图片" }
            require(world == null || database.worldDao().getById(world) != null) { "图片的世界已不存在" }
            val category = categoryForWorld(categoryId, world)
            dao.existingImport(stored.hash, world, categoryId, publicPool) ?: row.copy(
                isCommonFallback = category.assetType == GalleryAssetType.COMMON_POOL.name,
            ).also { check(dao.insertImage(it) != -1L) }
        } } catch (e: Exception) {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { removeUnreferenced(row) }
            throw e
        }
    }

    private suspend fun addFilenameBinding(image: GalleryImageEntity, name: String) {
        if (dao.bindings().any { it.imageId == image.id }) return
        val keywords = name.split(Regex("[ _-]+")).map(String::trim).filter { it.length >= 2 }.take(10)
        if (keywords.isNotEmpty()) saveBinding(GalleryBindingEntity(UUID.randomUUID().toString(), image.id,
            if (image.isCommonFallback) GalleryTarget.COMMON_ACTION.name else GalleryTarget.WORLD.name, image.worldId,
            null, Json.encodeToString(keywords), "[]", "[]", 1, true))
    }

    private suspend fun categoryForWorld(id: String, world: String?): GalleryCategoryEntity {
        val category = requireNotNull(dao.category(id)) { "图片分类已移除" }
        require(category.worldId == null || category.worldId == world) { "这个分类属于另一个世界" }
        return category
    }

    suspend fun createCategory(parentId: String, name: String, world: String? = null) = database.withTransaction {
        require(world == null || database.worldDao().getById(world) != null) { "图片的世界已不存在" }
        val parent = categoryForWorld(parentId, world)
        val title = name.trim().take(48)
        require(title.isNotBlank()) { "请填写子分类名称" }
        val siblings = dao.categories().filter { it.parentId == parentId && it.worldId == world }
        require(siblings.none { it.name.equals(title, true) }) { "这个分类下已有同名文件夹" }
        dao.insertCategories(listOf(GalleryCategoryEntity(UUID.randomUUID().toString(), title, parent.assetType,
            parentId, (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1, false, world)))
    }

    suspend fun configureCategory(category: GalleryCategoryEntity, name: String, move: Int = 0) = database.withTransaction {
        require(!category.isBuiltIn)
        val title = name.trim().take(48)
        require(title.isNotBlank()) { "请填写子分类名称" }
        val siblings = dao.categories().filter { it.parentId == category.parentId && it.worldId == category.worldId }
        require(siblings.none { it.id != category.id && it.name.equals(title, true) }) { "这个分类下已有同名文件夹" }
        val actual = siblings.indexOfFirst { it.id == category.id }
        check(actual >= 0) { "子分类已移除" }
        val order = siblings.toMutableList().apply { add((actual + move).coerceIn(indices), removeAt(actual)) }
        order.forEachIndexed { index, item -> dao.updateCategory(item.copy(sortOrder = index,
            name = if (item.id == category.id) title else item.name)) }
    }

    suspend fun deleteCategory(category: GalleryCategoryEntity) = database.withTransaction {
        val current = requireNotNull(dao.category(category.id)) { "子分类已移除" }
        val parent = requireNotNull(current.parentId) { "顶层分类不可删除" }
        require(!current.isBuiltIn)
        dao.moveCategoryImages(current.id, parent)
        dao.categories().filter { it.parentId == current.id }.forEach { dao.updateCategory(it.copy(parentId = parent)) }
        dao.deleteCategory(current.id)
    }

    suspend fun saveTag(id: String?, name: String) = database.withTransaction {
        val title = name.trim().take(40)
        require(title.isNotBlank()) { "请填写标签名称" }
        val tags = dao.tags()
        require(tags.none { it.id != id && it.name.equals(title, true) }) { "已有同名标签" }
        if (id == null) dao.insertTag(GalleryTagEntity(UUID.randomUUID().toString(), title, null, System.currentTimeMillis()))
        else dao.updateTag(requireNotNull(tags.firstOrNull { it.id == id }).copy(name = title))
    }

    suspend fun deleteTag(id: String) = dao.deleteTag(id)

    suspend fun saveImage(image: GalleryImageEntity, tags: Set<String>, assignWorld: String? = null) = database.withTransaction {
        val existing = requireNotNull(dao.image(image.id)) { "图片已移除" }
        require(image.title.isNotBlank()) { "请填写图片标题" }
        if (assignWorld != null) {
            require(existing.worldId == null && existing.sourceType != GallerySource.BUILTIN_ASSET.name) { "这张图片已有固定归属" }
            require(database.worldDao().getById(assignWorld) != null) { "图片的世界已不存在" }
        }
        categoryForWorld(image.categoryId, assignWorld ?: existing.worldId)
        dao.updateImage(existing.copy(title = image.title.trim().take(100), categoryId = image.categoryId, worldId = assignWorld ?: existing.worldId,
            isCommonFallback = image.isCommonFallback, isCollectible = image.isCollectible,
            isInPublicPool = image.isInPublicPool))
        dao.unlinkTags(image.id)
        dao.linkTags(tags.map { GalleryImageTagCrossRef(image.id, it) })
    }

    suspend fun batchUpdate(ids: Set<String>, category: String? = null, tags: Set<String> = emptySet(), common: Boolean? = null) = database.withTransaction {
        for (id in ids) {
            val row = dao.image(id) ?: continue
            if (category != null) categoryForWorld(category, row.worldId)
            dao.updateImage(row.copy(categoryId = category ?: row.categoryId, isCommonFallback = common ?: row.isCommonFallback))
            dao.linkTags(tags.map { GalleryImageTagCrossRef(id, it) })
        }
    }

    suspend fun saveBinding(binding: GalleryBindingEntity) = database.withTransaction {
        require(GalleryTarget.entries.any { it.name == binding.targetType })
        val image = requireNotNull(dao.image(binding.imageId)) { "图片已移除" }
        check(!image.archived) { "已归档图片不能新增绑定" }
        if (binding.targetType == GalleryTarget.WORLD.name && binding.targetId != null)
            require(image.isInPublicPool || image.worldId == null || image.worldId == binding.targetId) { "该图片归另一个世界所有" }
        dao.saveBinding(binding.copy(priority = binding.priority.coerceIn(1, 100)))
    }

    suspend fun deleteBinding(id: String) = dao.deleteBinding(id)

    suspend fun changeIllustration(record: MessageIllustrationEntity, image: GalleryImageEntity?) = database.withTransaction {
        val message = requireNotNull(database.messageDao().getById(record.messageId)) { "消息已移除" }
        require(!message.isDeleted && message.branchId == record.branchId) { "消息不可修改" }
        if (image == null) dao.removeIllustration(record.messageId, record.paragraphKey)
        else {
            val actual = requireNotNull(dao.image(image.id)) { "图片已移除" }
            require(actual.availableIn(message.worldId)) { "这张图在当前世界不可用" }
            dao.replaceIllustration(record.messageId, record.paragraphKey, actual.id)
            if (actual.isCollectible) dao.unlock(GalleryUnlockEntity(message.worldId, actual.id, System.currentTimeMillis()))
        }
    }

    suspend fun removeImages(ids: Set<String>) = fileMutation.withLock {
        val removed = database.withTransaction {
            buildList {
                for (id in ids) {
                    val image = dao.image(id) ?: continue
                    if (image.sourceType == GallerySource.BUILTIN_ASSET.name) continue
                    val inUse = dao.illustrationReferences(id) > 0 || dao.unlocks().any { it.imageId == id }
                    if (inUse) dao.updateImage(image.copy(archived = true))
                    else { dao.deleteImage(id); add(image) }
                }
            }
        }
        withContext(Dispatchers.IO) { removed.forEach { removeUnreferenced(it) } }
    }

    internal suspend fun removeWorldGallery(world: String): List<GalleryImageEntity> {
        dao.removeWorldIllustrations(world)
        val owned = dao.worldImages(world)
        val privateImages = owned.filterNot { it.isInPublicPool }
        privateImages.forEach { dao.deleteImage(it.id) }
        owned.filter { it.isInPublicPool }.forEach { dao.updateImage(it.copy(worldId = null)) }

        val categories = dao.categories().associateBy { it.id }
        val stillUsed = dao.images().flatMap { categories.galleryPath(it.categoryId) }.map { it.id }.toSet()
        for (category in categories.values.filter { it.worldId == world }) {
            if (category.id in stillUsed) dao.updateCategory(category.copy(worldId = null))
            else dao.deleteCategory(category.id)
        }
        return privateImages
    }

    internal suspend fun clearRemovedFiles(images: List<GalleryImageEntity>) = fileMutation.withLock {
        withContext(Dispatchers.IO) { images.forEach { removeUnreferenced(it) } }
    }

    internal suspend fun <T> withMediaFiles(action: suspend () -> T): T = fileMutation.withLock { action() }

    internal suspend fun undoRestore(files: Collection<StoredGalleryImage>) {
        for (file in files) if (dao.fileReferences(file.original) == 0)
            storage.removeFile(file.original, file.thumbnail)
    }

    private suspend fun removeUnreferenced(row: GalleryImageEntity) {
        if (dao.fileReferences(row.originalPath) == 0) storage.remove(row)
    }
}
