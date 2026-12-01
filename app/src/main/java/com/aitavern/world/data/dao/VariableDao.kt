package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.VariableEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VariableDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(variable: VariableEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(variables: List<VariableEntity>)

    @Update
    suspend fun update(variable: VariableEntity)

    @Delete
    suspend fun delete(variable: VariableEntity)

    @Query("SELECT * FROM variables WHERE id = :id")
    suspend fun getById(id: String): VariableEntity?

    @Query("SELECT * FROM variables WHERE id = :id")
    fun observeById(id: String): Flow<VariableEntity?>

    @Query("SELECT * FROM variables WHERE worldId = :worldId")
    suspend fun getByWorldId(worldId: String): List<VariableEntity>

    @Query("SELECT * FROM variables WHERE worldId = :worldId")
    fun observeByWorldId(worldId: String): Flow<List<VariableEntity>>

    @Query("SELECT * FROM variables WHERE worldId = :worldId AND name = :name")
    suspend fun getByName(worldId: String, name: String): VariableEntity?

    @Query("SELECT * FROM variables WHERE worldId = :worldId AND scope = :scope AND scopeId = :scopeId")
    suspend fun getByScope(worldId: String, scope: String, scopeId: String?): List<VariableEntity>

    @Query("DELETE FROM variables WHERE worldId = :worldId AND name = :name")
    suspend fun deleteByName(worldId: String, name: String)

    suspend fun upsert(variable: VariableEntity) {
        val existing = getByName(variable.worldId, variable.name)
        if (existing != null) {
            update(variable.copy(id = existing.id))
        } else {
            insert(variable)
        }
    }

    @Query("SELECT COUNT(*) FROM variables WHERE worldId = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
