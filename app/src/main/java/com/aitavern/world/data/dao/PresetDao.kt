package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.PresetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PresetDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(preset: PresetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(presets: List<PresetEntity>)

    @Update
    suspend fun update(preset: PresetEntity)

    @Delete
    suspend fun delete(preset: PresetEntity)

    @Query("SELECT * FROM presets WHERE id = :id")
    suspend fun getById(id: String): PresetEntity?

    @Query("SELECT * FROM presets WHERE id = :id")
    fun observeById(id: String): Flow<PresetEntity?>

    @Query("SELECT * FROM presets ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets ORDER BY updatedAt DESC")
    suspend fun getAll(): List<PresetEntity>

    @Query("SELECT * FROM presets WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefault(): PresetEntity?

    @Query("SELECT * FROM presets WHERE isDefault = 1 LIMIT 1")
    fun observeDefault(): Flow<PresetEntity?>

    @Query("UPDATE presets SET isDefault = 0 WHERE isDefault = 1 AND id != :id")
    suspend fun clearOtherDefaults(id: String)

    @Query("UPDATE presets SET promptOrder = :order, updatedAt = :now WHERE id = :id AND isDefault = 1 AND promptOrder = :expected")
    suspend fun replaceActivePromptOrder(id: String, expected: String, order: String, now: Long): Int

    @Query("UPDATE presets SET sourceJson = :source, updatedAt = :now WHERE id = :id AND isDefault = 1 AND sourceJson = :expected")
    suspend fun replaceActiveSource(id: String, expected: String, source: String, now: Long): Int

    @Query("SELECT COUNT(*) FROM presets")
    suspend fun count(): Int
}
