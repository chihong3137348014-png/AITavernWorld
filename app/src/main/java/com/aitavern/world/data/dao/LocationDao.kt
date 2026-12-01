package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.LocationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(location: LocationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(locations: List<LocationEntity>)

    @Update
    suspend fun update(location: LocationEntity)

    @Delete
    suspend fun delete(location: LocationEntity)

    @Query("SELECT * FROM locations WHERE id = :id")
    suspend fun getById(id: String): LocationEntity?

    @Query("SELECT * FROM locations WHERE id = :id")
    fun observeById(id: String): Flow<LocationEntity?>

    @Query("SELECT * FROM locations WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE world_id = :worldId")
    fun observeByWorld(worldId: String): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations WHERE parent_location_id = :parentLocationId")
    suspend fun getChildren(parentLocationId: String): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE world_id = :worldId AND location_type = :type")
    suspend fun getByType(worldId: String, type: String): List<LocationEntity>

    @Query("SELECT COUNT(*) FROM locations WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
