package com.aitavern.world.data.repository

import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.importexport.sillytavern.STWorldbookConverter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

/** A library source owns its text; per-world documents materialize the source for native scanning. */
class WorldbookLibraryRepository @Inject constructor(private val db: AppDatabase) {
    suspend fun source(id: String): WorldbookDocumentEntity {
        val book = db.worldbookDocumentDao().getById(id) ?: error("世界书已不存在")
        return book.sourceBookId?.let { db.worldbookDocumentDao().getById(it) ?: error("世界书原件已不存在") } ?: book
    }
    suspend fun entries(book: WorldbookDocumentEntity) = ids(book).mapNotNull { db.worldbookEntryDao().getById(it) }
    suspend fun create(name: String, text: String, worlds: Set<String> = emptySet(),
        id: String = UUID.randomUUID().toString()): WorldbookDocumentEntity = db.withTransaction {
        require(name.isNotBlank()) { "请填写世界书名称" }
        db.worldbookDocumentDao().getById(id)?.let { return@withTransaction it }
        val rows = STWorldbookConverter.importWorldbook(text, "")
        val book = WorldbookDocumentEntity(id, "", name, text,
            Json.encodeToString(rows.map { it.id }), System.currentTimeMillis())
        db.worldbookEntryDao().insertAll(rows); db.worldbookDocumentDao().insert(book)
        if (worlds.isNotEmpty()) setWorlds(book.id, worlds)
        book
    }
    suspend fun bindings(id: String): Set<String> {
        val root = source(id)
        return db.worldbookDocumentDao().getAll().filter { it.id == root.id || it.sourceBookId == root.id }
            .map { it.worldId }.filter { it.isNotBlank() && db.worldDao().getById(it) != null }.toSet()
    }
    suspend fun setWorlds(id: String, selected: Set<String>) = db.withTransaction {
        var root = source(id)
        require(!CardWorldBookRepository.isCardBook(root.id) && !CardScriptRepository.isRubyBook(root.id)) {
            "这份世界书只在原有世界或分支中使用"
        }
        selected.forEach { require(db.worldDao().getById(it) != null) { "所选世界已不存在，请重新选择" } }
        if (root.worldId.isNotBlank() && root.worldId !in selected) {
            val rows = entries(root)
            clearTiming(rows.map { it.id })
            db.worldbookEntryDao().insertAll(rows.map { it.copy(worldId = "") })
            root = root.copy(worldId = "", updatedAt = System.currentTimeMillis())
            db.worldbookDocumentDao().insert(root)
        }
        val children = db.worldbookDocumentDao().getAll().filter { it.sourceBookId == root.id }
        children.filter { it.worldId !in selected }.forEach { removeDocument(it) }
        val existing = children.filter { it.worldId in selected }.map { it.worldId }.toSet() + setOf(root.worldId)
        val text = STWorldbookConverter.exportWorldbook(entries(root), root.name, originalDocument = root.sourceJson)
        for (world in selected - existing) {
            val rows = STWorldbookConverter.importWorldbook(text, world)
            db.worldbookEntryDao().insertAll(rows)
            db.worldbookDocumentDao().insert(WorldbookDocumentEntity(UUID.randomUUID().toString(), world, root.name,
                text, Json.encodeToString(rows.map { it.id }), System.currentTimeMillis(), root.id))
        }
    }
    /** Called within the editor's transaction so readers cannot observe a partially updated set. */
    suspend fun synchronize(id: String) = db.withTransaction {
        val root = source(id)
        clearTiming(ids(root))
        val text = STWorldbookConverter.exportWorldbook(entries(root), root.name, originalDocument = root.sourceJson)
        for (child in db.worldbookDocumentDao().getAll().filter { it.sourceBookId == root.id }) {
            val old = entries(child).associateBy(::key)
            val rows = STWorldbookConverter.importWorldbook(text, child.worldId).map { fresh ->
                old[key(fresh)]?.let { previous -> fresh.copy(id = previous.id, createdAt = previous.createdAt,
                    metadata = JsonObject(metadata(previous) + metadata(fresh)).toString()) } ?: fresh
            }
            clearTiming(ids(child))
            (ids(child).toSet() - rows.map { it.id }.toSet()).forEach { entry -> db.worldbookEntryDao().getById(entry)?.let { db.worldbookEntryDao().delete(it) } }
            db.worldbookEntryDao().insertAll(rows)
            db.worldbookDocumentDao().insert(child.copy(name = root.name, sourceJson = text,
                entryIds = Json.encodeToString(rows.map { it.id }), updatedAt = System.currentTimeMillis()))
        }
    }
    suspend fun delete(id: String) = db.withTransaction {
        val root = source(id)
        val related = db.worldbookDocumentDao().getAll().filter { it.id == root.id || it.sourceBookId == root.id }
        related.filter { it.id != root.id }.forEach { removeDocument(it) }
        removeDocument(root)
    }

    internal suspend fun detachWorld(worldId: String) {
        val documents = db.worldbookDocumentDao().getAll()
        val worldDocuments = documents.filter { it.worldId == worldId }
        val sharedRoots = documents.filter { it.worldId != worldId }.mapNotNull { it.sourceBookId }.toSet()
        for (book in worldDocuments) {
            if (book.sourceBookId == null && book.id in sharedRoots) {
                val rows = entries(book)
                clearTiming(rows.map { it.id })
                db.worldbookEntryDao().insertAll(rows.map { it.copy(worldId = "") })
                db.worldbookDocumentDao().insert(book.copy(worldId = "", updatedAt = System.currentTimeMillis()))
            } else {
                removeDocument(book)
            }
        }
        val keptEntries = db.worldbookDocumentDao().getAll().flatMap(::ids).toSet()
        val orphaned = db.worldbookEntryDao().getByWorldId(worldId).filterNot { it.id in keptEntries }
        clearTiming(orphaned.map { it.id })
        orphaned.forEach { db.worldbookEntryDao().delete(it) }
    }

    private suspend fun removeDocument(book: WorldbookDocumentEntity) {
        val others = db.worldbookDocumentDao().getAll().filter { it.id != book.id }.flatMap(::ids).toSet()
        val owned = ids(book).filterNot { it in others }
        clearTiming(owned)
        owned.forEach { id -> db.worldbookEntryDao().getById(id)?.let { db.worldbookEntryDao().delete(it) } }
        db.worldbookDocumentDao().delete(book)
    }
    private suspend fun clearTiming(ids: List<String>) {
        ids.forEach { id -> db.worldbookActivationDao().getByEntry(id).forEach { db.worldbookActivationDao().delete(it) } }
    }
    private fun ids(book: WorldbookDocumentEntity) = Json.decodeFromString<List<String>>(book.entryIds)
    private fun metadata(row: WorldbookEntryEntity) = row.metadata?.let { Json.parseToJsonElement(it).jsonObject }.orEmpty()
    private fun key(row: WorldbookEntryEntity) = metadata(row)["st_entry_key"]?.jsonPrimitive?.contentOrNull ?: row.id
}
