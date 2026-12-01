package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldVersionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldVersionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(version: WorldVersionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(versions: List<WorldVersionEntity>)

    @Update
    suspend fun update(version: WorldVersionEntity)

    @Delete
    suspend fun delete(version: WorldVersionEntity)

    @Query("SELECT * FROM world_versions WHERE id = :id")
    suspend fun getById(id: String): WorldVersionEntity?

    @Query("SELECT * FROM world_versions WHERE id = :id")
    fun observeById(id: String): Flow<WorldVersionEntity?>

    @Query("SELECT * FROM world_versions WHERE world_id = :worldId ORDER BY version DESC")
    suspend fun getByWorld(worldId: String): List<WorldVersionEntity>

    @Query("SELECT * FROM world_versions WHERE world_id = :worldId ORDER BY version DESC")
    fun observeByWorldId(worldId: String): Flow<List<WorldVersionEntity>>

    @Query("SELECT MAX(version) FROM world_versions WHERE world_id = :worldId")
    suspend fun getLatestVersionNumber(worldId: String): Int?

    @Query("SELECT COUNT(*) FROM world_versions WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
