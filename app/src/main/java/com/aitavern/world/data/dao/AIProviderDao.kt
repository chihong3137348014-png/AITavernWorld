package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import com.aitavern.world.data.entity.AIProviderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AIProviderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(provider: AIProviderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(providers: List<AIProviderEntity>)

    @Update
    suspend fun update(provider: AIProviderEntity)

    @Delete
    suspend fun delete(provider: AIProviderEntity)

    @Query("SELECT * FROM ai_providers WHERE id = :id")
    suspend fun getById(id: String): AIProviderEntity?

    @Query("SELECT * FROM ai_providers WHERE id = :id")
    fun observeById(id: String): Flow<AIProviderEntity?>

    @Query("SELECT * FROM ai_providers ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AIProviderEntity>>

    @Query("SELECT * FROM ai_providers ORDER BY updatedAt DESC")
    suspend fun getAll(): List<AIProviderEntity>

    @Query("SELECT * FROM ai_providers WHERE isMainAI = 1 LIMIT 1")
    suspend fun getMainAI(): AIProviderEntity?

    @Query("SELECT * FROM ai_providers WHERE isSubAI = 1 LIMIT 1")
    suspend fun getSubAI(): AIProviderEntity?

    @Query("SELECT COUNT(*) FROM ai_providers")
    suspend fun count(): Int

    @Query("UPDATE ai_providers SET isMainAI = 0 WHERE id != :id")
    suspend fun clearOtherMain(id: String)

    @Query("UPDATE ai_providers SET isSubAI = 0 WHERE id != :id")
    suspend fun clearOtherSub(id: String)

    @Transaction
    suspend fun saveConnection(provider: AIProviderEntity) {
        if (provider.isMainAI) clearOtherMain(provider.id)
        if (provider.isSubAI) clearOtherSub(provider.id)
        insert(provider)
    }
}
