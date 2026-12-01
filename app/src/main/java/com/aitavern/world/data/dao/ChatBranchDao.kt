package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.ChatBranchEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatBranchDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(branch: ChatBranchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(branches: List<ChatBranchEntity>)

    @Update
    suspend fun update(branch: ChatBranchEntity)

    @Query("UPDATE chat_branches SET name = :name WHERE id = :id AND world_id = :worldId")
    suspend fun rename(worldId: String, id: String, name: String): Int

    @Delete
    suspend fun delete(branch: ChatBranchEntity)

    @Query("SELECT * FROM chat_branches WHERE id = :id")
    suspend fun getById(id: String): ChatBranchEntity?

    @Query("SELECT * FROM chat_branches WHERE id = :id")
    fun observeById(id: String): Flow<ChatBranchEntity?>

    @Query("SELECT * FROM chat_branches WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<ChatBranchEntity>

    @Query("SELECT * FROM chat_branches WHERE world_id = :worldId")
    fun observeByWorld(worldId: String): Flow<List<ChatBranchEntity>>

    @Query("SELECT * FROM chat_branches WHERE world_id = :worldId AND is_active = 1 LIMIT 1")
    suspend fun getActive(worldId: String): ChatBranchEntity?

    @Query("SELECT * FROM chat_branches WHERE world_id = :worldId AND is_active = 1 LIMIT 1")
    fun observeActive(worldId: String): Flow<ChatBranchEntity?>

    @Query("SELECT COUNT(*) FROM chat_branches WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
