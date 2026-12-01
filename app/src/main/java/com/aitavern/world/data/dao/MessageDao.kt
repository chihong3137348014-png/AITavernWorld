package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Update
    suspend fun update(message: MessageEntity)

    @Delete
    suspend fun delete(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE id = :id")
    fun observeById(id: String): Flow<MessageEntity?>

    @Query("SELECT * FROM messages WHERE world_id = :worldId AND is_deleted = 0")
    suspend fun getByWorldId(worldId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE world_id = :worldId AND is_deleted = 0")
    fun observeByWorldId(worldId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE branch_id = :branchId AND is_deleted = 0 ORDER BY created_at ASC, rowid ASC")
    suspend fun getByBranch(branchId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE branch_id = :branchId AND is_deleted = 0 ORDER BY created_at ASC, rowid ASC")
    fun observeByBranch(branchId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE parent_message_id = :parentMessageId AND is_deleted = 0")
    suspend fun getChildren(parentMessageId: String): List<MessageEntity>

    @Query("UPDATE messages SET is_deleted = 1 WHERE id = :id")
    suspend fun softDelete(id: String)

    @Query("UPDATE messages SET content = :content, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateContent(id: String, content: String, updatedAt: Long)

    @Query("SELECT * FROM messages WHERE branch_id = :branchId AND is_deleted = 0 AND role != 'STORY_EDIT' ORDER BY created_at DESC, rowid DESC LIMIT :limit")
    suspend fun getLatest(branchId: String, limit: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE branch_id = :branchId AND is_deleted = 0")
    suspend fun countByBranch(branchId: String): Int

    @Query("SELECT COUNT(*) FROM messages WHERE world_id = :worldId AND is_deleted = 0")
    suspend fun countByWorld(worldId: String): Int
}
