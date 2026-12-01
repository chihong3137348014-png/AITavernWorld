package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldStateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(state: WorldStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(states: List<WorldStateEntity>)

    @Update
    suspend fun update(state: WorldStateEntity)

    @Delete
    suspend fun delete(state: WorldStateEntity)

    @Query("SELECT * FROM world_states WHERE id = :id")
    suspend fun getById(id: String): WorldStateEntity?

    @Query("SELECT * FROM world_states WHERE id = :id")
    fun observeById(id: String): Flow<WorldStateEntity?>

    @Query("SELECT * FROM world_states WHERE world_id = :worldId ORDER BY version DESC")
    suspend fun getByWorldId(worldId: String): List<WorldStateEntity>

    @Query("SELECT * FROM world_states WHERE world_id = :worldId ORDER BY version DESC")
    fun observeByWorldId(worldId: String): Flow<List<WorldStateEntity>>

    @Query("SELECT * FROM world_states WHERE world_id = :worldId ORDER BY version DESC LIMIT 1")
    suspend fun getLatest(worldId: String): WorldStateEntity?

    @Query("SELECT * FROM world_states WHERE world_id = :worldId ORDER BY version DESC LIMIT 1")
    fun observeLatest(worldId: String): Flow<WorldStateEntity?>

    @Query("SELECT COUNT(*) FROM world_states WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
