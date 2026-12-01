package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.ModuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ModuleDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(module: ModuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(modules: List<ModuleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun seedMissing(modules: List<ModuleEntity>)

    @Update
    suspend fun update(module: ModuleEntity)

    @Delete
    suspend fun delete(module: ModuleEntity)

    @Query("SELECT * FROM modules WHERE id = :id")
    suspend fun getById(id: String): ModuleEntity?

    @Query("SELECT * FROM modules WHERE id = :id")
    fun observeById(id: String): Flow<ModuleEntity?>

    @Query("SELECT * FROM modules ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ModuleEntity>>

    @Query("SELECT * FROM modules ORDER BY updatedAt DESC")
    suspend fun getAll(): List<ModuleEntity>

    @Query("SELECT * FROM modules WHERE moduleType = :moduleType")
    suspend fun getByType(moduleType: String): List<ModuleEntity>

    @Query("SELECT COUNT(*) FROM modules")
    suspend fun count(): Int
}
