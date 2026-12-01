package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.EventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<EventEntity>)

    @Update
    suspend fun update(event: EventEntity)

    @Delete
    suspend fun delete(event: EventEntity)

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun getById(id: String): EventEntity?

    @Query("SELECT * FROM events WHERE id = :id")
    fun observeById(id: String): Flow<EventEntity?>

    @Query("SELECT * FROM events WHERE worldId = :worldId")
    suspend fun getByWorldId(worldId: String): List<EventEntity>

    @Query("SELECT * FROM events WHERE worldId = :worldId")
    fun observeByWorldId(worldId: String): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE worldId = :worldId ORDER BY createdAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getByWorldPaged(worldId: String, limit: Int, offset: Int): List<EventEntity>

    @Query("SELECT * FROM events WHERE worldId = :worldId ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(worldId: String, limit: Int): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE branchId = :branchId ORDER BY createdAt ASC")
    suspend fun getByBranch(branchId: String): List<EventEntity>

    @Query("SELECT COUNT(*) FROM events WHERE worldId = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
