package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(world: WorldEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(worlds: List<WorldEntity>)

    @Update
    suspend fun update(world: WorldEntity)

    @Delete
    suspend fun delete(world: WorldEntity)

    @Query("SELECT * FROM worlds WHERE id = :id")
    suspend fun getById(id: String): WorldEntity?

    @Query("SELECT * FROM worlds WHERE id = :id")
    fun observeById(id: String): Flow<WorldEntity?>

    @Query("SELECT * FROM worlds ORDER BY last_accessed_at DESC")
    fun observeAll(): Flow<List<WorldEntity>>

    @Query("SELECT * FROM worlds ORDER BY last_accessed_at DESC")
    suspend fun getAll(): List<WorldEntity>

    @Query("UPDATE worlds SET last_accessed_at = :timestamp WHERE id = :id")
    suspend fun touchLastAccessed(id: String, timestamp: Long)

    @Query("SELECT COUNT(*) FROM worlds")
    suspend fun count(): Int
}
