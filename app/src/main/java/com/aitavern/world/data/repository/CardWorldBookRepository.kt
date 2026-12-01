package com.aitavern.world.data.repository

import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.WorldCharacterEntity
import com.aitavern.world.data.entity.WorldbookDocumentEntity
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.data.importexport.sillytavern.STWorldbookConverter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import javax.inject.Inject

/** A card-created world owns one editable copy of its embedded lore. */
class CardWorldBookRepository @Inject constructor(private val db: AppDatabase) {
    suspend fun ensureWorld(worldId: String) = db.withTransaction {
        for (binding in db.worldCharacterDao().getByWorld(worldId)) {
            val data = STCharacterBookConverter.bindingSettings(binding) ?: continue
            if (data["cardWorld"] != JsonPrimitive(true) ||
                STCharacterBookConverter.EDITABLE_BOOK_BINDING in data) continue
            val card = db.characterDao().getById(binding.characterId) ?: continue
            if (card.characterBook == null) continue
            attach(binding, card)
        }
    }

    internal suspend fun attach(binding: WorldCharacterEntity, card: CharacterEntity) = db.withTransaction {
        val source = card.characterBook
        val data = requireNotNull(STCharacterBookConverter.bindingSettings(binding))
        if (STCharacterBookConverter.EDITABLE_BOOK_BINDING in data) return@withTransaction
        val id = "${PREFIX}${binding.id}"
        if (db.worldbookDocumentDao().getById(id) == null) {
            val root = source?.let { Json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())
            val name = (root["name"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
                ?: if (source == null) "${card.name} · 世界书" else "${card.name} · 随卡世界书"
            val bookSettings = JsonObject(root + mapOf("name" to JsonPrimitive(name), OWNER to JsonPrimitive(card.id)))
            val rows = STCharacterBookConverter.convert(card, binding.worldId, "${binding.id}:${binding.updatedAt}").map {
                it.copy(name = it.name.removePrefix("${card.name} · "),
                    metadata = JsonObject(Json.parseToJsonElement(requireNotNull(it.metadata)).jsonObject +
                    (STCharacterBookConverter.EDITABLE_BOOK_ENTRY to JsonPrimitive(id))).toString())
            }
            val editable = STWorldbookConverter.exportWorldbook(rows, name, originalDocument = bookSettings.toString())
            db.worldbookEntryDao().insertAll(rows)
            db.worldbookDocumentDao().insert(WorldbookDocumentEntity(id, binding.worldId, name, editable,
                Json.encodeToString(rows.map { it.id }), System.currentTimeMillis()))
        }
        // Keep the previous activation identity when upgrading an existing world.
        db.worldCharacterDao().update(binding.copy(instanceData = JsonObject(data +
            (STCharacterBookConverter.EDITABLE_BOOK_BINDING to JsonPrimitive(id))).toString()))
    }

    companion object {
        private const val PREFIX = "card-world-book-"
        internal const val OWNER = "x_stardream_card_owner"
        fun isCardBook(id: String) = id.startsWith(PREFIX)
    }
}
