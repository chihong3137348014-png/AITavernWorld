package com.aitavern.world.data.repository

import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.WorldEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorldRepository @Inject constructor(
    private val database: AppDatabase,
    private val worldbooks: WorldbookLibraryRepository,
    private val gallery: GalleryRepository,
) {
    private val worldDao = database.worldDao()
    
    suspend fun createWorld(
        name: String,
        description: String,
        rules: String = "[]"
    ): WorldEntity {
        val now = System.currentTimeMillis()
        val world = WorldEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            description = description,
            rules = rules,
            createdAt = now,
            updatedAt = now,
            isActive = true,
            lastAccessedAt = now
        )
        worldDao.insert(world)
        return world
    }
    
    suspend fun getWorld(id: String): WorldEntity? {
        return worldDao.getById(id)
    }
    
    fun observeWorld(id: String): Flow<WorldEntity?> {
        return worldDao.observeById(id)
    }
    
    fun observeAllWorlds(): Flow<List<WorldEntity>> {
        return worldDao.observeAll()
    }
    
    suspend fun getAllWorlds(): List<WorldEntity> {
        return worldDao.getAll()
    }
    
    suspend fun updateWorld(world: WorldEntity) {
        worldDao.update(world.copy(updatedAt = System.currentTimeMillis()))
    }
    
    suspend fun deleteWorld(id: String): Boolean {
        val removed = database.withTransaction {
            val world = worldDao.getById(id) ?: return@withTransaction null
            worldbooks.detachWorld(id)
            database.worldCharacterDao().deleteByWorld(id)
            val images = gallery.removeWorldGallery(id)
            val imported = database.characterDao().importedId(id)
            worldDao.delete(world)
            if (imported != null) database.characterDao().clearGalleryBindings(imported)
            images
        } ?: return false
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gallery.clearRemovedFiles(removed) }
        return true
    }
    
    suspend fun touch(id: String) {
        worldDao.touchLastAccessed(id, System.currentTimeMillis())
    }
    
    suspend fun setActive(id: String, isActive: Boolean) {
        val world = worldDao.getById(id) ?: return
        worldDao.update(world.copy(isActive = isActive, updatedAt = System.currentTimeMillis()))
    }
    
    suspend fun getWorldCount(): Int {
        return worldDao.count()
    }
}
