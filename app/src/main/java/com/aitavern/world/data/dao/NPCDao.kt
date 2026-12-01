package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.NPCEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NPCDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(npc: NPCEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(npcs: List<NPCEntity>)

    @Update
    suspend fun update(npc: NPCEntity)

    @Delete
    suspend fun delete(npc: NPCEntity)

    @Query("SELECT * FROM npcs WHERE id = :id")
    suspend fun getById(id: String): NPCEntity?

    @Query("SELECT * FROM npcs WHERE id = :id")
    fun observeById(id: String): Flow<NPCEntity?>

    @Query("SELECT * FROM npcs WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<NPCEntity>

    @Query("SELECT * FROM npcs WHERE world_id = :worldId")
    fun observeByWorld(worldId: String): Flow<List<NPCEntity>>

    @Query("SELECT * FROM npcs WHERE location_id = :locationId")
    suspend fun getByLocation(locationId: String): List<NPCEntity>

    @Query("SELECT COUNT(*) FROM npcs WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
