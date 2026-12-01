package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: MemoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(memories: List<MemoryEntity>)

    @Update
    suspend fun update(memory: MemoryEntity)

    @Delete
    suspend fun delete(memory: MemoryEntity)

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun getById(id: String): MemoryEntity?

    @Query("SELECT * FROM memories WHERE id = :id")
    fun observeById(id: String): Flow<MemoryEntity?>

    @Query("SELECT * FROM memories WHERE worldId = :worldId")
    suspend fun getByWorldId(worldId: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE worldId = :worldId")
    fun observeByWorldId(worldId: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE worldId = :worldId AND isArchived = 0")
    suspend fun getActive(worldId: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE worldId = :worldId AND memoryType = :type")
    suspend fun getByType(worldId: String, type: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE worldId = :worldId AND characterId = :characterId")
    suspend fun getByCharacter(worldId: String, characterId: String): List<MemoryEntity>

    @Query("UPDATE memories SET isArchived = 1 WHERE id = :id")
    suspend fun markArchived(id: String)

    @Query("SELECT * FROM memories WHERE worldId = :worldId AND content LIKE '%' || :query || '%'")
    suspend fun searchContent(worldId: String, query: String): List<MemoryEntity>

    @Query("SELECT COUNT(*) FROM memories WHERE worldId = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
