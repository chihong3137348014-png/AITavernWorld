package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.MapEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MapDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(map: MapEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(maps: List<MapEntity>)

    @Update
    suspend fun update(map: MapEntity)

    @Delete
    suspend fun delete(map: MapEntity)

    @Query("SELECT * FROM maps WHERE id = :id")
    suspend fun getById(id: String): MapEntity?

    @Query("SELECT * FROM maps WHERE id = :id")
    fun observeById(id: String): Flow<MapEntity?>

    @Query("SELECT * FROM maps WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<MapEntity>

    @Query("SELECT * FROM maps WHERE world_id = :worldId")
    fun observeByWorld(worldId: String): Flow<List<MapEntity>>

    @Query("SELECT COUNT(*) FROM maps WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
