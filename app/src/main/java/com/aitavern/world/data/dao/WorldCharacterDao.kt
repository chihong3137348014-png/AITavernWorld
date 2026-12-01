package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.WorldCharacterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldCharacterDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(worldCharacter: WorldCharacterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(worldCharacters: List<WorldCharacterEntity>)

    @Update
    suspend fun update(worldCharacter: WorldCharacterEntity)

    @Delete
    suspend fun delete(worldCharacter: WorldCharacterEntity)

    @Query("DELETE FROM world_characters WHERE world_id = :worldId")
    suspend fun deleteByWorld(worldId: String)

    @Query("SELECT * FROM world_characters WHERE id = :id")
    suspend fun getById(id: String): WorldCharacterEntity?

    @Query("SELECT * FROM world_characters WHERE id = :id")
    fun observeById(id: String): Flow<WorldCharacterEntity?>

    @Query("SELECT * FROM world_characters WHERE world_id = :worldId")
    suspend fun getByWorld(worldId: String): List<WorldCharacterEntity>

    @Query("SELECT * FROM world_characters WHERE world_id = :worldId")
    fun observeByWorld(worldId: String): Flow<List<WorldCharacterEntity>>

    @Query("SELECT * FROM world_characters WHERE world_id = :worldId AND character_id = :characterId")
    suspend fun getInstance(worldId: String, characterId: String): WorldCharacterEntity?

    @Query("SELECT COUNT(*) FROM world_characters WHERE world_id = :worldId")
    suspend fun countByWorld(worldId: String): Int
}
