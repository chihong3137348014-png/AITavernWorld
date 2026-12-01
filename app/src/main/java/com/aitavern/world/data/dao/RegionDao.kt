package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.RegionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RegionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(region: RegionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(regions: List<RegionEntity>)

    @Update
    suspend fun update(region: RegionEntity)

    @Delete
    suspend fun delete(region: RegionEntity)

    @Query("SELECT * FROM regions WHERE id = :id")
    suspend fun getById(id: String): RegionEntity?

    @Query("SELECT * FROM regions WHERE id = :id")
    fun observeById(id: String): Flow<RegionEntity?>

    @Query("SELECT * FROM regions WHERE map_id = :mapId")
    suspend fun getByMap(mapId: String): List<RegionEntity>

    @Query("SELECT * FROM regions WHERE map_id = :mapId")
    fun observeByMap(mapId: String): Flow<List<RegionEntity>>

    @Query("SELECT * FROM regions WHERE world_id = :worldId")
    suspend fun getByWorldId(worldId: String): List<RegionEntity>

    @Query("SELECT * FROM regions WHERE world_id = :worldId")
    fun observeByWorldId(worldId: String): Flow<List<RegionEntity>>

    @Query("SELECT COUNT(*) FROM regions WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
