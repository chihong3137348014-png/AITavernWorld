package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldbookEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldbookEntryDao {
    @Query("DELETE FROM worldbook_entries WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: WorldbookEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<WorldbookEntryEntity>)

    @Update
    suspend fun update(entry: WorldbookEntryEntity)

    @Delete
    suspend fun delete(entry: WorldbookEntryEntity)

    @Query("SELECT * FROM worldbook_entries WHERE id = :id")
    suspend fun getById(id: String): WorldbookEntryEntity?

    @Query("SELECT * FROM worldbook_entries WHERE id = :id")
    fun observeById(id: String): Flow<WorldbookEntryEntity?>

    @Query("SELECT * FROM worldbook_entries WHERE world_id = :worldId")
    suspend fun getByWorldId(worldId: String): List<WorldbookEntryEntity>

    @Query("SELECT * FROM worldbook_entries WHERE world_id = :worldId ORDER BY priority DESC")
    fun observeByWorld(worldId: String): Flow<List<WorldbookEntryEntity>>

    @Query("SELECT * FROM worldbook_entries WHERE world_id = :worldId AND is_enabled = 1 ORDER BY priority DESC, rowid ASC")
    suspend fun getEnabledByWorld(worldId: String): List<WorldbookEntryEntity>

    @Query("SELECT COUNT(*) FROM worldbook_entries WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
