package com.aitavern.world.data.dao

import androidx.room.*
import com.aitavern.world.data.entity.WorldbookDocumentEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.ByteArrayOutputStream

private const val CHUNK_BYTES = 262144
private const val CHUNKED_SOURCE = "<chunked worldbook json>"
private const val DOCUMENT_ROW = """
    SELECT id, worldId, name, entryIds, updatedAt, sourceBookId,
        CASE WHEN length(CAST(sourceJson AS BLOB)) > 524288 THEN '$CHUNKED_SOURCE'
             ELSE sourceJson END AS sourceJson
    FROM worldbook_documents
"""

data class WorldbookSummary(val id: String, val name: String)

@Dao
abstract class WorldbookDocumentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(document: WorldbookDocumentEntity)

    @Query("SELECT id, name FROM worldbook_documents WHERE sourceBookId IS NULL ORDER BY updatedAt DESC")
    abstract fun observeLibrarySummaries(): Flow<List<WorldbookSummary>>

    fun observeAll(): Flow<List<WorldbookDocumentEntity>> = observeRows().map { rows ->
        rows.mapNotNull { row -> if (row.sourceJson == CHUNKED_SOURCE) getById(row.id) else row }
    }

    @Transaction
    open suspend fun getById(id: String): WorldbookDocumentEntity? = readRow(id)?.let { restoreSource(it) }

    @Transaction
    open suspend fun getByWorld(worldId: String): List<WorldbookDocumentEntity> = readWorldRows(worldId).map { restoreSource(it) }

    @Transaction
    open suspend fun getAll(): List<WorldbookDocumentEntity> = readRows().map { restoreSource(it) }

    @Delete
    abstract suspend fun delete(document: WorldbookDocumentEntity)

    @Query("$DOCUMENT_ROW ORDER BY updatedAt DESC")
    protected abstract fun observeRows(): Flow<List<WorldbookDocumentEntity>>

    @Query("$DOCUMENT_ROW WHERE id = :id")
    protected abstract suspend fun readRow(id: String): WorldbookDocumentEntity?

    @Query("$DOCUMENT_ROW WHERE worldId = :worldId")
    protected abstract suspend fun readWorldRows(worldId: String): List<WorldbookDocumentEntity>

    @Query(DOCUMENT_ROW)
    protected abstract suspend fun readRows(): List<WorldbookDocumentEntity>

    @Query("""
        WITH RECURSIVE payload(data) AS (
            SELECT CAST(sourceJson AS BLOB) FROM worldbook_documents WHERE id = :id
        ), parts(byte_at) AS (
            SELECT 1
            UNION ALL
            SELECT byte_at + $CHUNK_BYTES FROM parts CROSS JOIN payload
            WHERE byte_at + $CHUNK_BYTES <= length(data)
        )
        SELECT substr(data, byte_at, $CHUNK_BYTES)
        FROM payload CROSS JOIN parts ORDER BY byte_at
    """)
    protected abstract suspend fun readSourceChunks(id: String): List<ByteArray>

    private suspend fun restoreSource(row: WorldbookDocumentEntity): WorldbookDocumentEntity {
        if (row.sourceJson != CHUNKED_SOURCE) return row
        val bytes = ByteArrayOutputStream()
        for (chunk in readSourceChunks(row.id)) bytes.write(chunk)
        return row.copy(sourceJson = bytes.toString(Charsets.UTF_8.name()))
    }
}
