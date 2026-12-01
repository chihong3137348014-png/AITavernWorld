package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.ResourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResourceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(resource: ResourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(resources: List<ResourceEntity>)

    @Update
    suspend fun update(resource: ResourceEntity)

    @Delete
    suspend fun delete(resource: ResourceEntity)

    @Query("SELECT * FROM resources WHERE id = :id")
    suspend fun getById(id: String): ResourceEntity?

    @Query("SELECT * FROM resources WHERE id = :id")
    fun observeById(id: String): Flow<ResourceEntity?>

    @Query("SELECT * FROM resources ORDER BY updatedAt DESC")
    suspend fun getAll(): List<ResourceEntity>

    @Query("SELECT * FROM resources ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE resourceType = :resourceType")
    suspend fun getByType(resourceType: String): List<ResourceEntity>

    @Query("SELECT * FROM resources WHERE name LIKE '%' || :query || '%'")
    suspend fun searchByName(query: String): List<ResourceEntity>

    @Query("SELECT COUNT(*) FROM resources")
    suspend fun count(): Int
}
