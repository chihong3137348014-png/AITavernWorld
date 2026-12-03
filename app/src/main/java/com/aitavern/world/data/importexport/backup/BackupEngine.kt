package com.aitavern.world.data.importexport.backup

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.database.LegacyGalleryImage
import com.aitavern.world.data.database.upgradeGalleryCategories
import com.aitavern.world.data.entity.GalleryCategoryEntity
import com.aitavern.world.data.entity.GallerySource
import com.aitavern.world.data.repository.GalleryRepository
import com.aitavern.world.data.repository.StoredGalleryImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class BackupSnapshot(val format: Int, val world: String?, val includeGalleryMedia: Boolean,
    val rows: Map<String, List<JsonObject>>)

@Singleton
class BackupEngine @Inject constructor(private val database: AppDatabase, private val gallery: GalleryRepository) {
    suspend fun backupFullApp(outputFile: File, includeGalleryMedia: Boolean = false) = export(outputFile, null, includeGalleryMedia)
    suspend fun backupWorld(worldId: String, outputFile: File, includeGalleryMedia: Boolean = false) = export(outputFile, worldId, includeGalleryMedia)
    suspend fun restoreFullApp(inputFile: File, strategy: RestoreStrategy = RestoreStrategy.MERGE) = restore(inputFile, strategy)
    suspend fun restoreWorld(inputFile: File, strategy: RestoreStrategy = RestoreStrategy.CREATE_COPY) = restore(inputFile, strategy)

    private suspend fun export(output: File, world: String?, includeMedia: Boolean): BackupResult = withContext(Dispatchers.IO) {
        try {
            gallery.ensureBuiltIns()
            val snapshot = database.withTransaction {
                val db = database.openHelper.writableDatabase
                val rows = tables.associateWith { table -> readTable(db, table) }
                val chosen = if (world == null) rows else selectWorld(rows, world)
                val images = chosen["gallery_images"].orEmpty().map { row ->
                    if (row.text("sourceType") == GallerySource.BUILTIN_ASSET.name)
                        JsonObject(row.filterKeys { it in setOf("id", "sourceType") }) else row
                }
                BackupSnapshot(FORMAT, world, includeMedia, chosen + ("gallery_images" to images))
            }
            val media = database.galleryDao().images().associateBy { it.id }
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("stardream.json"))
                val manifest = Json.encodeToString(BackupSnapshot.serializer(), snapshot).toByteArray()
                require(manifest.size <= MAX_MANIFEST) { "备份的剧情与设定数据超过上限" }
                zip.write(manifest)
                zip.closeEntry()
                if (includeMedia) for (row in snapshot.rows["gallery_images"].orEmpty().distinctBy { it.text("sha256") }) {
                    if (row.text("sourceType") == GallerySource.BUILTIN_ASSET.name) continue
                    val image = requireNotNull(media[row.text("id")]) { "一张图片在备份期间被移除，请重试" }
                    zip.putNextEntry(ZipEntry("gallery/${image.sha256}"))
                    gallery.storage.open(image).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            BackupResult.Success(output.absolutePath, output.length())
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { output.delete(); BackupResult.Error(e.message ?: "备份失败") }
    }

    private suspend fun restore(input: File, strategy: RestoreStrategy): RestoreResult = withContext(Dispatchers.IO) {
        try {
            val isZip = input.inputStream().buffered().use { it.read() == 'P'.code && it.read() == 'K'.code }
            if (isZip) ZipFile(input).use { zip ->
                val manifest = requireNotNull(zip.getEntry("stardream.json")) { "这个文件不是星梦带存档的备份" }
                require(manifest.size in 1..MAX_MANIFEST.toLong()) { "备份清单超出长度范围" }
                val snapshot = zip.getInputStream(manifest).use {
                    Json.decodeFromString<BackupSnapshot>(it.readBounded(MAX_MANIFEST).toString(Charsets.UTF_8))
                }
                restoreSnapshot(snapshot, strategy, zip)
            } else {
                val legacy = input.inputStream().buffered().use {
                    LegacyBackup.json.decodeFromString<LegacyBackup>(it.readBounded(MAX_MANIFEST).toString(Charsets.UTF_8).removePrefix("\uFEFF"))
                }
                restoreSnapshot(BackupSnapshot(FORMAT, legacy.world?.id, false, legacy.rows()), strategy, zip = null)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { RestoreResult.Error(e.message ?: "无法恢复备份") }
    }

    private suspend fun restoreSnapshot(snapshot: BackupSnapshot, strategy: RestoreStrategy, zip: ZipFile?): RestoreResult {
        val oldFormat = snapshot.format == 2
        require((oldFormat || snapshot.format == FORMAT) && snapshot.rows.keys.all { it in tables || oldFormat && it in legacyGalleryTables }) {
            "备份格式不匹配"
        }
        require(snapshot.world == null || snapshot.rows["worlds"].orEmpty().singleOrNull()?.text("id") == snapshot.world) {
            "单世界备份的世界编号不匹配"
        }
        gallery.ensureBuiltIns()
        return gallery.withMediaFiles {
            val media = mutableMapOf<String, StoredGalleryImage>()
            try {
                if (zip != null) restoreMedia(zip, snapshot, media)
                val rows = database.withTransaction {
                    val db = database.openHelper.writableDatabase
                    val builtins = readTable(db, "gallery_images").filter { it.text("sourceType") == GallerySource.BUILTIN_ASSET.name }
                        .associateBy { it.text("id") }
                    val migrated = if (oldFormat) upgradeGalleryRows(snapshot.rows, builtins) else snapshot.rows
                    val verified = withMedia(migrated, media, builtins).mapValues { (table, records) ->
                        val allowed = columns(db, table).map { it.first }.toSet()
                        if (zip == null) records.map { LegacyBackup.storageNames(table, allowed, it) }
                        else records.also { require(it.all { row -> row.keys.all { key -> key in allowed } }) { "备份包含未知字段" } }
                    }
                    val replace = strategy == RestoreStrategy.REPLACE && snapshot.world == null
                    if (replace) for (table in tables.asReversed()) {
                        if (zip != null || table in snapshot.rows) db.delete(table, null, null)
                    }
                    val remapped = if (replace) verified else remap(verified, db)
                    for (table in tables) for (row in remapped[table].orEmpty()) {
                        val conflict = if (table in sharedTables) SQLiteDatabase.CONFLICT_IGNORE else SQLiteDatabase.CONFLICT_ABORT
                        db.insert(table, conflict, values(row))
                    }
                    verified
                }
                RestoreResult.Success(rows["worlds"].orEmpty().size, rows["characters"].orEmpty().size)
            } catch (e: Exception) {
                withContext(NonCancellable) { gallery.undoRestore(media.values) }
                throw e
            }
        }
    }

    private fun upgradeGalleryRows(rows: Map<String, List<JsonObject>>, builtins: Map<String?, JsonObject>): Map<String, List<JsonObject>> {
        fun JsonObject.required(key: String) = requireNotNull(text(key)) { "旧版图库备份缺少分类字段" }
        val categories = rows["gallery_categories"].orEmpty().map { row ->
            GalleryCategoryEntity(row.required("id"), row.required("name"), row.required("assetType"), row.text("parentId"),
                row.required("sortOrder").toInt(), row.required("isBuiltIn") in setOf("1", "true"), row.text("worldId"))
        }
        val images = rows["gallery_images"].orEmpty().mapNotNull { row ->
            val id = row.required("id")
            val category = row.text("categoryId") ?: builtins[id]?.text("categoryId") ?: return@mapNotNull null
            LegacyGalleryImage(id, category, row.text("worldId"))
        }
        val tags = rows["gallery_tags"].orEmpty() + rows["galleryTags"].orEmpty()
        val links = rows["gallery_image_tags"].orEmpty() + rows["galleryImageTags"].orEmpty()
        val upgrade = upgradeGalleryCategories(categories, images,
            tags.associate { it.required("id") to it.required("name") },
            links.groupBy({ it.required("imageId") }, { it.required("tagId") }))
        val created = upgrade.created.map { row -> buildJsonObject {
            put("id", row.id)
            put("name", row.name)
            put("assetType", row.assetType)
            put("parentId", row.parentId)
            put("sortOrder", row.sortOrder)
            put("isBuiltIn", 0)
            put("worldId", row.worldId)
        } }
        val normalized = rows["gallery_images"].orEmpty().map { row ->
            val root = upgrade.imageRoots[row.text("id")]
            if (root == null) row else JsonObject(row + ("categoryId" to JsonPrimitive(root)))
        }
        return rows.filterKeys { it !in legacyGalleryTables } + mapOf(
            "gallery_categories" to (rows["gallery_categories"].orEmpty() + created),
            "gallery_images" to normalized,
            "gallery_image_categories" to upgrade.memberships.map { link -> buildJsonObject {
                put("imageId", link.imageId)
                put("categoryId", link.categoryId)
            } },
        )
    }

    private fun restoreMedia(zip: ZipFile, snapshot: BackupSnapshot, media: MutableMap<String, StoredGalleryImage>) {
        if (!snapshot.includeGalleryMedia) return
        var bytes = 0L
        snapshot.rows["gallery_images"].orEmpty().filter { it.text("sourceType") != GallerySource.BUILTIN_ASSET.name }
            .distinctBy { it.text("sha256") }.forEach { row ->
                val hash = requireNotNull(row.text("sha256")).lowercase()
                require(Regex("[0-9a-f]{64}").matches(hash)) { "备份含无效图片指纹" }
                val file = requireNotNull(zip.getEntry("gallery/$hash")) { "备份少了一张图片" }
                require(file.size in 1..32L * 1024 * 1024) { "备份含无效图片大小" }
                bytes += file.size
                require(bytes <= 1024L * 1024 * 1024) { "图片备份超过 1 GB" }
                val contents = zip.getInputStream(file).use { it.readBounded(32 * 1024 * 1024) }
                val checksum = MessageDigest.getInstance("SHA-256").digest(contents).joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(checksum == hash) { "图片内容与备份指纹不符" }
                val stored = contents.inputStream().use { gallery.storage.store(it) }
                media[hash] = stored
            }
    }

    private fun withMedia(rows: Map<String, List<JsonObject>>, media: Map<String, StoredGalleryImage>, builtins: Map<String?, JsonObject>): Map<String, List<JsonObject>> {
        val images = rows["gallery_images"].orEmpty().mapNotNull { row ->
            if (row.text("sourceType") == GallerySource.BUILTIN_ASSET.name) return@mapNotNull builtins[row.text("id")]?.let { base ->
                JsonObject(base + row.filterKeys { it in setOf("title", "categoryId", "isCollectible", "isCommonFallback", "isInPublicPool") })
            }
            val file = media[row.text("sha256")?.lowercase()] ?: return@mapNotNull null
            JsonObject(row + mapOf("originalPath" to JsonPrimitive(file.original), "thumbnailPath" to (file.thumbnail?.let(::JsonPrimitive) ?: JsonNull),
                "mimeType" to JsonPrimitive(file.mime), "width" to JsonPrimitive(file.width), "height" to JsonPrimitive(file.height),
                "fileSize" to JsonPrimitive(file.size)))
        }
        val ids = images.mapNotNull { it.text("id") }.toSet()
        return rows + mapOf("gallery_images" to images) + galleryLinks.associateWith { table ->
            rows[table].orEmpty().filter { it.text("imageId") in ids }
        }
    }

    private fun selectWorld(rows: Map<String, List<JsonObject>>, world: String): Map<String, List<JsonObject>> {
        val worlds = rows["worlds"].orEmpty().filter { it.text("id") == world }
        require(worlds.size == 1) { "找不到要备份的世界" }
        val selected = rows.mapValues { (_, values) -> values.filter { it.text("world_id") == world || it.text("worldId") == world } }.toMutableMap()
        selected["worlds"] = worlds
        val charIds = selected["world_characters"].orEmpty().mapNotNull { it.text("character_id") }.toSet()
        val moduleIds = selected["world_modules"].orEmpty().mapNotNull { it.text("module_id") }.toSet()
        selected["characters"] = rows["characters"].orEmpty().filter { it.text("id") in charIds }
        selected["modules"] = rows["modules"].orEmpty().filter { it.text("id") in moduleIds }
        val allDocs = rows["worldbook_documents"].orEmpty()
        val rootIds = selected["worldbook_documents"].orEmpty().mapNotNull { it.text("sourceBookId") }.toSet()
        val documents = (selected["worldbook_documents"].orEmpty() + allDocs.filter { it.text("id") in rootIds }).distinct()
        selected["worldbook_documents"] = documents
        val entryIds = documents.flatMap { doc -> doc.text("entryIds")?.let { Json.decodeFromString<List<String>>(it) }.orEmpty() }.toSet()
        selected["worldbook_entries"] = rows["worldbook_entries"].orEmpty().filter { it.text("id") in entryIds || it.text("world_id") == world }
        val branches = selected["chat_branches"].orEmpty().mapNotNull { it.text("id") }.toSet()
        selected["message_illustrations"] = rows["message_illustrations"].orEmpty().filter { it.text("branchId") in branches }
        val imageIds = (selected["message_illustrations"].orEmpty() + selected["gallery_unlocks"].orEmpty())
            .mapNotNull { it.text("imageId") }.toSet()
        val galleryCharacters = charIds + selected["imported_world_cards"].orEmpty().mapNotNull { it.text("id") }
        val boundTargets = setOf(world) + galleryCharacters +
            listOf("locations", "npcs").flatMap { table -> selected[table].orEmpty().mapNotNull { it.text("id") } }
        val categoryBindings = rows["gallery_character_categories"].orEmpty().filter { it.text("characterId") in galleryCharacters }
        selected["gallery_character_categories"] = categoryBindings
        val boundCategories = categoryBindings.mapNotNull { it.text("categoryId") }.toSet()
        val categories = rows["gallery_categories"].orEmpty().associateBy { it.text("id") }
        val children = categories.values.groupBy({ it.text("parentId") }, { it.text("id") })
        val boundTree = boundCategories.toMutableSet()
        val folders = ArrayDeque(boundCategories)
        while (folders.isNotEmpty()) {
            val next = children[folders.removeFirst()].orEmpty().filterNotNull().filter(boundTree::add)
            folders.addAll(next)
        }
        val members = rows["gallery_image_categories"].orEmpty().filter { it.text("categoryId") in boundTree }
            .mapNotNull { it.text("imageId") }.toSet()
        val boundImages = rows["gallery_bindings"].orEmpty().filter { it.text("targetId") in boundTargets }.mapNotNull { it.text("imageId") }
        val images = rows["gallery_images"].orEmpty().filter {
            it.text("worldId") == world || it.text("id") in imageIds ||
                ((it.text("id") in boundImages || it.text("id") in members) && (it["isInPublicPool"] as? JsonPrimitive)?.intOrNull == 1)
        }.map { row -> if (row.text("worldId") == world) row else JsonObject(row + ("worldId" to JsonNull)) }
        selected["gallery_images"] = images
        val keptImages = images.mapNotNull { it.text("id") }.toSet()
        for (table in listOf("gallery_bindings", "gallery_image_categories"))
            selected[table] = rows[table].orEmpty().filter { it.text("imageId") in keptImages }
        selected["gallery_character_image_exclusions"] = rows["gallery_character_image_exclusions"].orEmpty().filter {
            it.text("imageId") in keptImages && it.text("characterId") in galleryCharacters
        }
        val neededCategories = (images.mapNotNull { it.text("categoryId") } +
            selected["gallery_image_categories"].orEmpty().mapNotNull { it.text("categoryId") } + boundCategories +
            categories.values.filter { it.text("worldId") == world }.mapNotNull { it.text("id") }).toMutableSet()
        val discovered = mutableSetOf<String>()
        for (start in neededCategories.toList()) {
            var current: String? = start
            while (current != null && discovered.add(current)) {
                neededCategories.add(current)
                current = categories[current]?.text("parentId")
            }
        }
        selected["gallery_categories"] = categories.filterKeys { it in neededCategories }.values.map { row ->
            if (row.text("worldId") == world) row else JsonObject(row + ("worldId" to JsonNull))
        }
        val assetTags = rows["asset_tags"].orEmpty().associateBy { it.text("id") }
        val assets = mapOf("WORLD" to setOf(world), "CHARACTER" to charIds, "MODULE" to moduleIds,
            "WORLDBOOK" to documents.mapNotNull { it.text("id") }.toSet())
        selected["asset_tag_links"] = rows["asset_tag_links"].orEmpty().filter { link ->
            link.text("entityId") in assets[assetTags[link.text("tagId")]?.text("scope")].orEmpty()
        }
        val tagIds = selected["asset_tag_links"].orEmpty().mapNotNull { it.text("tagId") }.toSet()
        selected["asset_tags"] = assetTags.filterKeys { it in tagIds }.values.toList()
        return selected
    }

    private fun remap(rows: Map<String, List<JsonObject>>, db: SupportSQLiteDatabase): Map<String, List<JsonObject>> {
        val ids = mutableMapOf<String, String>()
        val assetTagsByName = readTable(db, "asset_tags").associateBy { it.text("scope") to it.text("nameKey") }
        for (tag in rows["asset_tags"].orEmpty()) {
            val old = tag.text("id") ?: continue
            val key = tag.text("scope") to tag.text("nameKey")
            ids[old] = assetTagsByName[key]?.text("id") ?: UUID.randomUUID().toString()
        }
        for ((table, records) in rows) {
            for (row in records) {
                val id = row.text("id") ?: continue
                val builtin = row.text("sourceType") == GallerySource.BUILTIN_ASSET.name ||
                    (row["isBuiltIn"] as? JsonPrimitive)?.intOrNull == 1
                if (table !in listOf("modules", "presets", "asset_tags") && !builtin) ids[id] = UUID.randomUUID().toString()
            }
        }
        for (book in rows["worldbook_documents"].orEmpty()) {
            val id = book.text("id") ?: continue
            if (id.startsWith("card-world-book-")) ids[id] = "card-world-book-" + (ids[id.removePrefix("card-world-book-")] ?: UUID.randomUUID())
            if (id.startsWith("ruby-branch-book-")) ids[id] = "ruby-branch-book-" + (ids[id.removePrefix("ruby-branch-book-")] ?: UUID.randomUUID())
        }
        return rows.mapValues { (table, values) -> values.map { row ->
            JsonObject(row.mapValues { (key, value) ->
                when {
                    key == "isDefault" && table == "presets" -> JsonPrimitive(0)
                    key in structuredColumns -> rewrite(value, ids, parse = true)
                    key in referenceColumns -> rewrite(value, ids, parse = false)
                    else -> value
                }
            })
        } }
    }

    private fun rewrite(value: JsonElement, ids: Map<String, String>, parse: Boolean): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValues { (_, child) -> rewrite(child, ids, false) })
        is JsonArray -> JsonArray(value.map { rewrite(it, ids, false) })
        is JsonPrimitive -> when {
            !value.isString -> value
            value.content in ids -> JsonPrimitive(ids.getValue(value.content))
            parse && value.content.firstOrNull() in listOf('{', '[') -> runCatching {
                JsonPrimitive(rewrite(Json.parseToJsonElement(value.content), ids, false).toString())
            }.getOrDefault(value)
            else -> value
        }
    }

    private fun readTable(db: SupportSQLiteDatabase, table: String): List<JsonObject> {
        val columns = columns(db, table)
        val projection = columns.joinToString { (name, text) ->
            if (text) "CASE WHEN length(CAST(`$name` AS BLOB)) > $CHUNK_BYTES THEN NULL ELSE `$name` END, length(CAST(`$name` AS BLOB))"
            else "`$name`, NULL"
        }
        return db.query("SELECT rowid, $projection FROM `$table`").use { cursor -> buildList {
            while (cursor.moveToNext()) add(buildJsonObject {
                columns.forEachIndexed { index, (name, isText) ->
                    val field = 1 + 2 * index
                    val bytes = if (isText) cursor.getInt(field + 1) else 0
                    val value = if (bytes > CHUNK_BYTES) JsonPrimitive(readLongText(db, table, name, cursor.getLong(0), bytes))
                    else when (cursor.getType(field)) {
                        Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(cursor.getLong(field))
                        Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(cursor.getDouble(field))
                        Cursor.FIELD_TYPE_STRING -> JsonPrimitive(cursor.getString(field))
                        else -> JsonNull
                    }
                    put(name, value)
                }
            })
        } }
    }

    private fun columns(db: SupportSQLiteDatabase, table: String): List<Pair<String, Boolean>> =
        db.query("PRAGMA table_info(`$table`)").use { cursor -> buildList {
            while (cursor.moveToNext()) add(cursor.getString(1) to cursor.getString(2).equals("TEXT", true))
        } }

    private fun readLongText(db: SupportSQLiteDatabase, table: String, column: String, row: Long, size: Int): String {
        require(size <= MAX_MANIFEST) { "单条数据超出备份上限" }
        val output = ByteArrayOutputStream(size)
        for (offset in 0 until size step CHUNK_BYTES) db.query(SimpleSQLiteQuery(
            "SELECT substr(CAST(`$column` AS BLOB), ?, ?) FROM `$table` WHERE rowid = ?", arrayOf(offset + 1, CHUNK_BYTES, row),
        )).use { part -> if (part.moveToFirst()) output.write(part.getBlob(0)) }
        return output.toByteArray().toString(Charsets.UTF_8)
    }

    private fun values(row: JsonObject) = ContentValues().apply {
        for ((key, value) in row) when {
            value == JsonNull -> putNull(key)
            value !is JsonPrimitive -> error("备份字段类型错误")
            value.isString -> put(key, value.content)
            value.longOrNull != null -> put(key, value.long)
            value.doubleOrNull != null -> put(key, value.double)
            value.booleanOrNull != null -> put(key, value.boolean)
            else -> error("备份字段类型错误")
        }
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "备份条目大小超过上限" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private companion object {
        const val FORMAT = 3
        const val MAX_MANIFEST = 96 * 1024 * 1024
        const val CHUNK_BYTES = 24 * 1024
        val tables = listOf("worlds", "characters", "modules", "presets", "world_states", "world_versions", "imported_world_cards",
            "chat_branches", "messages", "maps", "regions", "locations", "npcs", "world_characters", "world_modules",
            "memories", "variables", "events", "resources", "worldbook_entries", "worldbook_documents", "worldbook_activations",
            "asset_tags", "asset_tag_links", "gallery_categories", "gallery_images", "gallery_image_categories", "gallery_bindings",
            "gallery_character_categories", "gallery_character_image_exclusions", "gallery_unlocks", "message_illustrations")
        val legacyGalleryTables = setOf("gallery_tags", "gallery_image_tags", "galleryTags", "galleryImageTags")
        val sharedTables = setOf("modules", "presets", "asset_tags", "asset_tag_links", "gallery_categories", "gallery_images",
            "gallery_image_categories", "gallery_bindings", "gallery_character_categories", "gallery_character_image_exclusions")
        val galleryLinks = setOf("gallery_image_categories", "gallery_bindings", "gallery_character_image_exclusions",
            "gallery_unlocks", "message_illustrations")
        val referenceColumns = setOf("id", "world_id", "worldId", "branch_id", "branchId", "parent_branch_id", "branch_from_message_id",
            "messageId", "parent_message_id", "character_id", "characterId", "location_id", "parent_location_id", "module_id", "world_state_id", "map_id", "region_id",
            "entry_id", "sourceBookId", "imageId", "tagId", "entityId", "categoryId", "parentId", "targetId", "parent_id")
        val structuredColumns = setOf("entryIds", "instance_data", "metadata", "sourceJson", "state_data")
        fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    }
}

enum class RestoreStrategy { REPLACE, MERGE, CREATE_COPY }

sealed class BackupResult {
    data class Success(val path: String, val sizeBytes: Long) : BackupResult()
    data class Error(val message: String) : BackupResult()
}

sealed class RestoreResult {
    data class Success(val worldsRestored: Int, val charactersRestored: Int) : RestoreResult()
    data class Error(val message: String) : RestoreResult()
}
