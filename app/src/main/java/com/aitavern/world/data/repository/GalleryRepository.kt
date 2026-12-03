package com.aitavern.world.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.importexport.UniversalImportDetector
import com.aitavern.world.data.importexport.sillytavern.STCardReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.File
import java.math.BigInteger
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
    val imageCategories = dao.observeImageCategories()
    val bindings = dao.observeBindings()
    val unlocks = dao.observeUnlocks()
    val characterCategories = dao.observeCharacterCategories()

    fun characterImages(characterId: String) = dao.observeCharacterImages(characterId)

    suspend fun ensureBuiltIns() = installer.install()

    suspend fun importImage(uri: Uri, categoryId: String, world: String? = null,
        publicPool: Boolean = false, categoryIds: List<String> = emptyList()): GalleryImageEntity =
        importInto(categoryId, emptyList(), world, publicPool, categoryIds, GallerySource.LOCAL_COPY) { storage.import(uri) }

    suspend fun importDirectory(treeUri: Uri, categoryId: String, world: String?, publicPool: Boolean = false,
        categoryIds: List<String> = emptyList()): Pair<Int, Int> = withContext(Dispatchers.IO) {
        ensureBuiltIns()
        val uris = mutableListOf<Pair<Uri, List<String>>>()
        val visited = mutableSetOf<String>()
        fun scan(document: String, path: List<String>) {
            if (path.size > 32 || !visited.add(document)) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, document)
            val fields = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            requireNotNull(context.contentResolver.query(children, fields, null, null, null)) { "无法读取图片文件夹" }.use { cursor ->
                while (uris.size < 300 && cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val mime = cursor.getString(1).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        scan(id, path + cursor.getString(2).orEmpty().ifBlank { "未命名文件夹" })
                    } else if (mime.startsWith("image/")) {
                        uris.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, id) to path)
                    }
                }
            }
        }
        scan(DocumentsContract.getTreeDocumentId(treeUri), emptyList())
        var failed = 0
        for ((uri, path) in uris) try {
            importInto(categoryId, path, world, publicPool, categoryIds, GallerySource.LOCAL_COPY) { storage.import(uri) }
        }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { failed++ }
        (uris.size - failed) to failed
    }

    suspend fun importUrl(url: String, categoryId: String, world: String?, publicPool: Boolean = false,
        categoryIds: List<String> = emptyList()): GalleryImageEntity =
        importInto(categoryId, emptyList(), world, publicPool, categoryIds, GallerySource.REMOTE_CACHE) { storage.cache(url) }

    suspend fun importZip(uri: Uri, categoryId: String, world: String?, publicPool: Boolean = false,
        categoryIds: List<String> = emptyList()): Pair<Int, Int> = withContext(Dispatchers.IO) {
        ensureBuiltIns()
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
                    val name = entry.name.replace('\\', '/')
                    val parts = name.split('/')
                    require(!name.startsWith('/') && parts.size <= 33 &&
                        parts.none { it.isBlank() || it == "." || it == ".." || ':' in it }) { "图包含无效的目录路径" }
                    zip.getInputStream(entry).use { input ->
                        importInto(categoryId, parts.dropLast(1), world, publicPool, categoryIds, GallerySource.LOCAL_COPY) {
                            storage.store(input)
                        }
                    }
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
        for ((_, bytes) in STCardReader.embeddedGalleryImages(card.sourceJson))
            bind(bytes.inputStream().use { importBytes(it, GalleryAssetType.CHARACTER.name, world) })
        count
    }

    private suspend fun importBytes(input: InputStream, categoryId: String, world: String?): GalleryImageEntity =
        importInto(categoryId, emptyList(), world, false, emptyList(), GallerySource.LOCAL_COPY) {
            withContext(Dispatchers.IO) { storage.store(input) }
        }

    private suspend fun importInto(categoryId: String, path: List<String>, world: String?, publicPool: Boolean,
        categoryIds: List<String>, source: GallerySource, store: suspend () -> StoredGalleryImage): GalleryImageEntity =
        fileMutation.withLock {
            ensureBuiltIns()
            require(!publicPool || world == null) { "请从公共池导入共享图片" }
            val start = importCategory(categoryId, emptyList(), world, publicPool)
            val selected = categoryIds.distinct().map { importCategory(it, emptyList(), world, publicPool) }
            val destination = if (path.isEmpty()) start else importCategory(start, path, world, publicPool)
            saveStored(store(), start, selected + destination, world, source, publicPool)
        }

    private suspend fun saveStored(stored: StoredGalleryImage, categoryId: String, categoryIds: List<String>,
        world: String?, source: GallerySource, publicPool: Boolean): GalleryImageEntity {
        val row = GalleryImageEntity(UUID.randomUUID().toString(), world, categoryId, "", source.name,
            stored.original, stored.thumbnail, stored.hash, stored.mime, stored.width, stored.height, stored.size,
            isCommonFallback = false, isCollectible = true, archived = false, createdAt = System.currentTimeMillis(),
            isInPublicPool = publicPool)
        return try { database.withTransaction {
            require(world == null || database.worldDao().getById(world) != null) { "图片的世界已不存在" }
            val (root, selected) = categorySelection(categoryId, categoryIds, world, includeStart = false)
            val existing = dao.existingImport(stored.hash, world, root.id, publicPool)
            if (existing != null) {
                dao.linkCategories(selected.map { GalleryImageCategoryCrossRef(existing.id, it.id) })
                return@withTransaction existing
            }
            val categoryName = GalleryAssetType.entries.firstOrNull { it.name == root.id }?.libraryLabel ?: root.name
            val prefix = selected.map { it.name }.distinct().joinToString("-").ifBlank { categoryName }.take(80)
            val next = (dao.titlesWithPrefix(prefix).mapNotNull { title ->
                title.substring(prefix.length).takeIf { suffix -> suffix.isNotEmpty() && suffix.all { it in '0'..'9' } }
                    ?.toBigIntegerOrNull()
            }.maxOrNull() ?: BigInteger.ZERO) + BigInteger.ONE
            val image = row.copy(categoryId = root.id, title = prefix + next,
                isCommonFallback = root.assetType == GalleryAssetType.COMMON_POOL.name)
            check(dao.insertImage(image) != -1L)
            dao.linkCategories(selected.map { GalleryImageCategoryCrossRef(image.id, it.id) })
            image
        } } catch (e: Exception) {
            withContext(NonCancellable + Dispatchers.IO) { removeUnreferenced(row) }
            throw e
        }
    }

    private suspend fun importCategory(root: String, path: List<String>, world: String?, publicPool: Boolean): String = database.withTransaction {
        require(world == null || database.worldDao().getById(world) != null) { "图片的世界已不存在" }
        val selected = requireNotNull(dao.category(root)) { "图片分类已移除" }
        val source = if (publicPool && selected.worldId != null) dao.categories().associateBy { it.id }.galleryPath(root)
            else emptyList()
        var parent = categoryForWorld(source.firstOrNull()?.id ?: root, world)
        for (segment in source.drop(1).map { it.name } + path) {
            val name = segment.trim().replace('/', '∕').replace('／', '∕').take(48)
            require(name.isNotBlank() && name !in listOf(".", "..")) { "文件夹名称无效" }
            val siblings = dao.categories().filter { it.parentId == parent.id && it.worldId == world }
            parent = siblings.firstOrNull { it.name.equals(name, true) } ?: GalleryCategoryEntity(
                UUID.randomUUID().toString(), name, parent.assetType, parent.id,
                (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1, false, world,
            ).also { dao.insertCategories(listOf(it)) }
        }
        parent.id
    }

    private suspend fun categoryForWorld(id: String, world: String?): GalleryCategoryEntity {
        val category = requireNotNull(dao.category(id)) { "图片分类已移除" }
        require(category.worldId == null || category.worldId == world) { "这个分类属于另一个世界" }
        return category
    }

    private suspend fun categorySelection(categoryId: String, selectedIds: Collection<String>, world: String?,
        includeStart: Boolean = true): Pair<GalleryCategoryEntity, List<GalleryCategoryEntity>> {
        val primary = categoryForWorld(categoryId, world)
        val categories = dao.categories().associateBy { it.id }
        val root = categories.galleryPath(primary.id).first()
        val ids = (if (includeStart && primary.parentId != null) listOf(primary.id) + selectedIds else selectedIds)
            .filter { it != root.id }.distinct()
        val selected = ids.map { id ->
            val category = requireNotNull(categories[id]) { "图片分类已移除" }
            require(category.worldId == null || category.worldId == world) { "这个分类属于另一个世界" }
            require(categories.galleryPath(id).first().id == root.id) { "请在同一个一级分类下选择子分类" }
            category
        }
        return root to selected
    }

    private suspend fun replaceCategories(imageId: String, selected: List<GalleryCategoryEntity>) {
        dao.unlinkCategories(imageId)
        dao.linkCategories(selected.map { GalleryImageCategoryCrossRef(imageId, it.id) })
    }

    suspend fun createCategory(parentId: String, name: String, world: String? = null, publicPool: Boolean = false) = database.withTransaction {
        require(world == null || database.worldDao().getById(world) != null) { "图片的世界已不存在" }
        val destination = if (publicPool) importCategory(parentId, emptyList(), world, true) else parentId
        val parent = categoryForWorld(destination, world)
        val title = name.trim().take(48)
        require(title.isNotBlank() && title !in listOf(".", "..") && '/' !in title && '／' !in title) { "请填写有效的子分类名称" }
        val siblings = dao.categories().filter { it.parentId == destination && it.worldId == world }
        require(siblings.none { it.name.equals(title, true) }) { "这个分类下已有同名文件夹" }
        GalleryCategoryEntity(UUID.randomUUID().toString(), title, parent.assetType, destination,
            (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1, false, world).also { dao.insertCategories(listOf(it)) }
    }

    suspend fun configureCategory(category: GalleryCategoryEntity, name: String, move: Int = 0) = database.withTransaction {
        require(!category.isBuiltIn)
        val title = name.trim().take(48)
        require(title.isNotBlank() && title !in listOf(".", "..") && '/' !in title && '／' !in title) { "请填写有效的子分类名称" }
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
        // Old direct writers may still have a child in the primary category column.
        val categories = dao.categories().associateBy { it.id }
        val root = categories.galleryPath(current.id).first()
        dao.images().filter { it.categoryId == current.id }.forEach { dao.updateImage(it.copy(categoryId = root.id)) }
        val siblings = categories.values.filter { it.parentId == parent && it.id != current.id }.toMutableList()
        categories.values.filter { it.parentId == current.id }.forEach { child ->
            val names = siblings.filter { it.worldId == child.worldId }.map { it.name.lowercase() }.toSet()
            val name = if (child.name.lowercase() !in names) child.name else (2..Int.MAX_VALUE)
                .asSequence().map { number -> "${child.name.take(40)} ($number)" }.first { it.lowercase() !in names }
            child.copy(parentId = parent, name = name).also { dao.updateCategory(it); siblings.add(it) }
        }
        dao.deleteCategory(current.id)
    }

    suspend fun saveImage(image: GalleryImageEntity, categoryIds: Set<String>, assignWorld: String? = null) = database.withTransaction {
        val existing = requireNotNull(dao.image(image.id)) { "图片已移除" }
        require(image.title.isNotBlank()) { "请填写图片标题" }
        if (assignWorld != null) {
            require(existing.worldId == null && existing.sourceType != GallerySource.BUILTIN_ASSET.name) { "这张图片已有固定归属" }
            require(database.worldDao().getById(assignWorld) != null) { "图片的世界已不存在" }
        }
        val world = assignWorld ?: existing.worldId
        val (root, selected) = categorySelection(image.categoryId, categoryIds, world)
        dao.updateImage(existing.copy(title = image.title.trim().take(100), categoryId = root.id, worldId = world,
            isCommonFallback = image.isCommonFallback, isCollectible = image.isCollectible,
            isInPublicPool = image.isInPublicPool))
        replaceCategories(image.id, selected)
    }

    suspend fun batchUpdate(ids: Set<String>, category: String? = null, categoryIds: Set<String>? = null,
        common: Boolean? = null, publicPool: Boolean? = null) = database.withTransaction {
        for (id in ids) {
            val row = dao.image(id) ?: continue
            val selected = if (category != null || categoryIds != null)
                categorySelection(category ?: row.categoryId, categoryIds.orEmpty(), row.worldId) else null
            dao.updateImage(row.copy(categoryId = selected?.first?.id ?: row.categoryId,
                isCommonFallback = common ?: row.isCommonFallback, isInPublicPool = publicPool ?: row.isInPublicPool))
            if (selected != null) replaceCategories(id, selected.second)
        }
    }

    suspend fun bindCharacter(characterId: String, imageIds: Set<String>, categoryIds: Set<String>): GalleryImageEntity? =
        database.withTransaction {
            require(database.characterDao().getById(characterId) != null) { "人物已移除" }
            val direct = dao.bindings().filter { it.targetType == GalleryTarget.CHARACTER.name && it.targetId == characterId }
                .mapTo(hashSetOf()) { it.imageId }
            val images = imageIds.map { id ->
                val image = requireNotNull(dao.image(id)) { "图片已移除" }
                require(!image.archived) { "已归档图片不能新增绑定" }
                dao.includeCharacterImage(characterId, id)
                if (id !in direct) dao.saveBinding(GalleryBindingEntity(
                    UUID.randomUUID().toString(), id, GalleryTarget.CHARACTER.name, characterId,
                    null, "[]", "[]", "[]", 1, false,
                ))
                image
            }
            val categoryBindings = categoryIds.map { id ->
                val category = requireNotNull(dao.category(id)) { "子分类已移除" }
                require(category.parentId != null) { "请选择子分类" }
                GalleryCharacterCategoryEntity(characterId, id)
            }
            dao.bindCharacterCategories(categoryBindings)
            images.firstOrNull() ?: dao.characterImages(characterId).firstOrNull()
        }

    suspend fun unbindCharacterImage(characterId: String, imageId: String) = database.withTransaction {
        dao.unbindCharacterImage(characterId, imageId)
        if (dao.characterImages(characterId).any { it.id == imageId })
            dao.excludeCharacterImage(GalleryCharacterImageExclusionEntity(characterId, imageId))
    }

    suspend fun unbindCharacterCategory(characterId: String, categoryId: String) =
        dao.unbindCharacterCategory(characterId, categoryId)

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
        if (image == null) dao.removeIllustration(record.messageId, record.paragraphKey, record.slot)
        else {
            val actual = requireNotNull(dao.image(image.id)) { "图片已移除" }
            require(actual.availableIn(message.worldId)) { "这张图在当前世界不可用" }
            dao.replaceIllustration(record.messageId, record.paragraphKey, actual.id, record.slot)
            if (actual.isCollectible) dao.unlock(GalleryUnlockEntity(message.worldId, actual.id, System.currentTimeMillis()))
        }
    }

    suspend fun removeImages(ids: Set<String>) = fileMutation.withLock {
        withContext(NonCancellable) {
            val removed = database.withTransaction {
                buildList {
                    for (id in ids) {
                        val image = dao.image(id) ?: continue
                        if (image.sourceType == GallerySource.BUILTIN_ASSET.name) continue
                        dao.deleteImage(id)
                        add(image)
                    }
                }
            }
            withContext(Dispatchers.IO) { removed.forEach { removeUnreferenced(it) } }
        }
    }

    internal suspend fun removeWorldGallery(world: String): List<GalleryImageEntity> {
        dao.removeWorldIllustrations(world)
        val owned = dao.worldImages(world)
        val privateImages = owned.filterNot { it.isInPublicPool }
        privateImages.forEach { dao.deleteImage(it.id) }
        owned.filter { it.isInPublicPool }.forEach { dao.updateImage(it.copy(worldId = null)) }

        val categories = dao.categories().associateBy { it.id }
        val membership = dao.imageCategories().groupBy { it.imageId }
        val stillUsed = dao.images().flatMap { image ->
            (listOf(image.categoryId) + membership[image.id].orEmpty().map { it.categoryId })
                .flatMap(categories::galleryPath)
        }.map { it.id }.toSet()
        for (category in categories.values.filter { it.worldId == world }) {
            if (category.id in stillUsed) dao.updateCategory(category.copy(worldId = null))
            else dao.deleteCategory(category.id)
        }
        return privateImages
    }

    internal suspend fun clearRemovedFiles(images: List<GalleryImageEntity>) = fileMutation.withLock {
        withContext(NonCancellable + Dispatchers.IO) { images.forEach { removeUnreferenced(it) } }
    }

    internal suspend fun <T> withMediaFiles(action: suspend () -> T): T = fileMutation.withLock { action() }

    internal suspend fun undoRestore(files: Collection<StoredGalleryImage>) {
        for (file in files) if (dao.fileReferences(file.original) == 0 && dao.contentReferences(file.hash) == 0)
            storage.removeFile(file.original, file.thumbnail)
    }

    private suspend fun removeUnreferenced(row: GalleryImageEntity) {
        if (dao.fileReferences(row.originalPath) == 0 && dao.contentReferences(row.sha256) == 0)
            storage.remove(row)
    }
}
