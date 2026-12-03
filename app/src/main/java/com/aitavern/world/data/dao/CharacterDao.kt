package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.ImportedWorldCardEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.ByteArrayOutputStream

// Both the raw card and its separately stored worldbook can exceed Android's cursor window.
private const val CHUNKED_JSON = "<chunked character json>"
private const val CHUNK_BYTES = 262144
private const val DIRECT_BYTES = 65536
private const val CHARACTER_COLUMNS = """
    SELECT id, name, avatar_path, tags, created_at, updated_at,
        CASE WHEN length(CAST(description AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE description END AS description,
        CASE WHEN length(CAST(personality AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE personality END AS personality,
        CASE WHEN length(CAST(scenario AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE scenario END AS scenario,
        CASE WHEN length(CAST(first_message AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE first_message END AS first_message,
        CASE WHEN length(CAST(example_dialogue AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE example_dialogue END AS example_dialogue,
        CASE WHEN length(CAST(system_prompt AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON' ELSE system_prompt END AS system_prompt,
        CASE WHEN length(CAST(character_book AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON'
             ELSE character_book END AS character_book,
        CASE WHEN length(CAST(source_json AS BLOB)) > $DIRECT_BYTES THEN '$CHUNKED_JSON'
             ELSE source_json END AS source_json
"""
private const val CHARACTER_ROW = "$CHARACTER_COLUMNS FROM characters"
private const val IMPORTED_ROW = "$CHARACTER_COLUMNS FROM imported_world_cards"
private const val CHARACTER_FIELD = """CASE :field
    WHEN 'description' THEN description WHEN 'personality' THEN personality WHEN 'scenario' THEN scenario
    WHEN 'first_message' THEN first_message WHEN 'example_dialogue' THEN example_dialogue
    WHEN 'system_prompt' THEN system_prompt WHEN 'character_book' THEN character_book ELSE source_json END"""

@Dao
abstract class CharacterDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(character: CharacterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(characters: List<CharacterEntity>)

    @Insert
    abstract suspend fun insertImported(card: ImportedWorldCardEntity)

    @Update
    abstract suspend fun update(character: CharacterEntity)

    @Transaction
    open suspend fun replaceAvatar(id: String, path: String?): String? {
        val row = readRow(id) ?: readImportedRow(id) ?: error("人物已不存在")
        if (writeAvatar(id, path) == 0) writeImportedAvatar(id, path)
        return row.avatarPath
    }

    @Query("UPDATE characters SET avatar_path = :path WHERE id = :id")
    protected abstract suspend fun writeAvatar(id: String, path: String?): Int

    @Query("UPDATE imported_world_cards SET avatar_path = :path WHERE id = :id")
    protected abstract suspend fun writeImportedAvatar(id: String, path: String?): Int

    @Delete
    abstract suspend fun delete(character: CharacterEntity)

    @Transaction
    open suspend fun deleteWithWorldBindings(id: String) {
        if (readRow(id) == null) return
        deleteWorldBindings(id)
        deleteById(id)
        clearGalleryBindings(id)
    }

    @Transaction
    open suspend fun clearGalleryBindings(id: String) {
        if (readRow(id) != null || readImportedRow(id) != null) return
        deleteGalleryCategoryBindings(id)
        deleteGalleryExclusions(id)
        deleteGalleryImageBindings(id)
    }

    @Query("SELECT id FROM imported_world_cards WHERE world_id = :worldId")
    abstract suspend fun importedId(worldId: String): String?

    @Query("DELETE FROM gallery_character_categories WHERE characterId = :id")
    protected abstract suspend fun deleteGalleryCategoryBindings(id: String)

    @Query("DELETE FROM gallery_character_image_exclusions WHERE characterId = :id")
    protected abstract suspend fun deleteGalleryExclusions(id: String)

    @Query("DELETE FROM gallery_bindings WHERE targetType = 'CHARACTER' AND targetId = :id")
    protected abstract suspend fun deleteGalleryImageBindings(id: String)

    @Query("DELETE FROM world_characters WHERE character_id = :id")
    protected abstract suspend fun deleteWorldBindings(id: String)

    @Query("DELETE FROM characters WHERE id = :id")
    protected abstract suspend fun deleteById(id: String)

    @Transaction
    open suspend fun getById(id: String): CharacterEntity? = (readRow(id) ?: readImportedRow(id))?.let { restoreJson(it) }

    fun observeById(id: String): Flow<CharacterEntity?> = combine(observeRow(id), observeImportedRow(id)) { library, imported ->
        val row = library ?: imported
        if (row?.hasChunkedJson() == true) getById(id) else row
    }

    fun observeAll(): Flow<List<CharacterEntity>> = observeRows().map { rows ->
        rows.mapNotNull { row -> if (row.hasChunkedJson()) getById(row.id) else row }
    }

    @Transaction
    open suspend fun getAll(): List<CharacterEntity> = readRows().map { restoreJson(it) }

    @Transaction
    open suspend fun searchByName(query: String): List<CharacterEntity> =
        searchRows(query).map { restoreJson(it) }

    @Query("SELECT COUNT(*) FROM characters")
    abstract suspend fun count(): Int

    @Query("$CHARACTER_ROW WHERE id = :id")
    protected abstract suspend fun readRow(id: String): CharacterEntity?

    @Query("$IMPORTED_ROW WHERE id = :id")
    protected abstract suspend fun readImportedRow(id: String): CharacterEntity?

    @Query("$CHARACTER_ROW WHERE id = :id")
    protected abstract fun observeRow(id: String): Flow<CharacterEntity?>

    @Query("$IMPORTED_ROW WHERE id = :id")
    protected abstract fun observeImportedRow(id: String): Flow<CharacterEntity?>

    @Query("$CHARACTER_ROW ORDER BY updated_at DESC")
    protected abstract fun observeRows(): Flow<List<CharacterEntity>>

    @Query("$CHARACTER_ROW ORDER BY updated_at DESC")
    protected abstract suspend fun readRows(): List<CharacterEntity>

    @Query("$CHARACTER_ROW WHERE name LIKE '%' || :query || '%'")
    protected abstract suspend fun searchRows(query: String): List<CharacterEntity>

    @Query("""
        WITH RECURSIVE payload(data) AS (
            SELECT CAST($CHARACTER_FIELD AS BLOB)
            FROM characters WHERE id = :id
            UNION ALL
            SELECT CAST($CHARACTER_FIELD AS BLOB)
            FROM imported_world_cards WHERE id = :id AND NOT EXISTS (SELECT 1 FROM characters WHERE id = :id)
        ), parts(byte_at) AS (
            SELECT 1
            UNION ALL
            SELECT byte_at + $CHUNK_BYTES FROM parts CROSS JOIN payload
            WHERE byte_at + $CHUNK_BYTES <= length(data)
        )
        SELECT substr(data, byte_at, $CHUNK_BYTES)
        FROM payload CROSS JOIN parts ORDER BY byte_at
    """)
    protected abstract suspend fun readJsonChunks(id: String, field: String): List<ByteArray>

    private fun CharacterEntity.hasChunkedJson() = CHUNKED_JSON in listOf(sourceJson, characterBook,
        description, personality, scenario, firstMessage, exampleDialogue, systemPrompt)

    private suspend fun restoreJson(row: CharacterEntity): CharacterEntity {
        if (!row.hasChunkedJson()) return row
        suspend fun restore(value: String?, field: String): String? = if (value == CHUNKED_JSON) joinJson(row.id, field) else value
        return row.copy(
            description = restore(row.description, "description").orEmpty(),
            personality = restore(row.personality, "personality").orEmpty(),
            scenario = restore(row.scenario, "scenario").orEmpty(),
            firstMessage = restore(row.firstMessage, "first_message").orEmpty(),
            exampleDialogue = restore(row.exampleDialogue, "example_dialogue").orEmpty(),
            systemPrompt = restore(row.systemPrompt, "system_prompt"),
            sourceJson = restore(row.sourceJson, "source_json"),
            characterBook = restore(row.characterBook, "character_book"),
        )
    }

    private suspend fun joinJson(id: String, field: String): String {
        // Decode after joining so a multibyte character can straddle a chunk boundary.
        val bytes = ByteArrayOutputStream()
        for (chunk in readJsonChunks(id, field)) bytes.write(chunk)
        return bytes.toString(Charsets.UTF_8.name())
    }
}
