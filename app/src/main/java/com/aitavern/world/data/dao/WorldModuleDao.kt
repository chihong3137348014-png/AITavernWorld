package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldModuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldModuleDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(worldModule: WorldModuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(worldModules: List<WorldModuleEntity>)

    @Update
    suspend fun update(worldModule: WorldModuleEntity)

    @Delete
    suspend fun delete(worldModule: WorldModuleEntity)

    @Query("SELECT * FROM world_modules WHERE id = :id")
    suspend fun getById(id: String): WorldModuleEntity?

    @Query("SELECT * FROM world_modules WHERE id = :id")
    fun observeById(id: String): Flow<WorldModuleEntity?>

    @Query("SELECT * FROM world_modules WHERE worldId = :worldId")
    suspend fun getByWorld(worldId: String): List<WorldModuleEntity>

    @Query("SELECT * FROM world_modules WHERE worldId = :worldId")
    fun observeByWorld(worldId: String): Flow<List<WorldModuleEntity>>

    @Query("SELECT * FROM world_modules WHERE worldId = :worldId AND isEnabled = 1")
    suspend fun getEnabled(worldId: String): List<WorldModuleEntity>

    @Query("SELECT * FROM world_modules WHERE worldId = :worldId AND moduleId = :moduleId")
    suspend fun getInstance(worldId: String, moduleId: String): WorldModuleEntity?

    @Query("SELECT COUNT(*) FROM world_modules WHERE worldId = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
