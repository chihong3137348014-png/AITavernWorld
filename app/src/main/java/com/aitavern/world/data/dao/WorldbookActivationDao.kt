package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldbookActivationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldbookActivationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(activation: WorldbookActivationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(activations: List<WorldbookActivationEntity>)

    @Update
    suspend fun update(activation: WorldbookActivationEntity)

    @Delete
    suspend fun delete(activation: WorldbookActivationEntity)

    @Query("SELECT * FROM worldbook_activations WHERE id = :id")
    suspend fun getById(id: String): WorldbookActivationEntity?

    @Query("SELECT * FROM worldbook_activations WHERE id = :id")
    fun observeById(id: String): Flow<WorldbookActivationEntity?>

    @Query("SELECT * FROM worldbook_activations WHERE entry_id = :entryId")
    suspend fun getByEntry(entryId: String): List<WorldbookActivationEntity>

    @Query("SELECT * FROM worldbook_activations WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<WorldbookActivationEntity>

    @Query("SELECT * FROM worldbook_activations WHERE world_id = :worldId")
    fun observeByWorldId(worldId: String): Flow<List<WorldbookActivationEntity>>

    @Query("SELECT COUNT(*) FROM worldbook_activations WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
