package com.aitavern.world.data.repository

import com.aitavern.world.data.dao.AIProviderDao
import com.aitavern.world.data.entity.AIProviderEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AIProviderRepository @Inject constructor(
    private val aiProviderDao: AIProviderDao
) {
    
    suspend fun create(
        name: String,
        providerType: String,
        apiBaseUrl: String,
        apiKeyEncrypted: String,
        defaultModel: String? = null,
        availableModels: String? = null,
        customHeaders: String? = null,
        extraParams: String? = null,
        isMainAI: Boolean = false,
        isSubAI: Boolean = false,
        isEnabled: Boolean = true
    ): AIProviderEntity {
        // If marking as main/sub AI, clear existing first
        if (isMainAI) {
            clearMainAI()
        }
        if (isSubAI) {
            clearSubAI()
        }
        
        val now = System.currentTimeMillis()
        val provider = AIProviderEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            providerType = providerType,
            apiBaseUrl = apiBaseUrl,
            apiKeyEncrypted = apiKeyEncrypted,
            defaultModel = defaultModel,
            availableModels = availableModels,
            customHeaders = customHeaders,
            extraParams = extraParams,
            isMainAI = isMainAI,
            isSubAI = isSubAI,
            isEnabled = isEnabled,
            createdAt = now,
            updatedAt = now
        )
        aiProviderDao.insert(provider)
        return provider
    }
    
    suspend fun update(provider: AIProviderEntity) {
        aiProviderDao.update(provider.copy(updatedAt = System.currentTimeMillis()))
    }
    
    suspend fun delete(id: String) {
        val provider = aiProviderDao.getById(id)
        if (provider != null) {
            aiProviderDao.delete(provider)
        }
    }
    
    suspend fun getById(id: String): AIProviderEntity? {
        return aiProviderDao.getById(id)
    }
    
    fun observeById(id: String): Flow<AIProviderEntity?> {
        return aiProviderDao.observeById(id)
    }
    
    fun observeAll(): Flow<List<AIProviderEntity>> {
        return aiProviderDao.observeAll()
    }
    
    suspend fun getAll(): List<AIProviderEntity> {
        return aiProviderDao.getAll()
    }
    
    suspend fun getMainAI(): AIProviderEntity? {
        return aiProviderDao.getMainAI()
    }
    
    suspend fun getSubAI(): AIProviderEntity? {
        return aiProviderDao.getSubAI()
    }
    
    suspend fun setMainAI(id: String) {
        // Clear existing main AI
        clearMainAI()
        
        // Set the new main AI
        val provider = aiProviderDao.getById(id) ?: return
        aiProviderDao.update(
            provider.copy(isMainAI = true, updatedAt = System.currentTimeMillis())
        )
    }
    
    suspend fun setSubAI(id: String) {
        // Clear existing sub AI
        clearSubAI()
        
        // Set the new sub AI
        val provider = aiProviderDao.getById(id) ?: return
        aiProviderDao.update(
            provider.copy(isSubAI = true, updatedAt = System.currentTimeMillis())
        )
    }
    
    suspend fun setEnabled(id: String, enabled: Boolean) {
        val provider = aiProviderDao.getById(id) ?: return
        aiProviderDao.update(
            provider.copy(isEnabled = enabled, updatedAt = System.currentTimeMillis())
        )
    }
    
    /**
     * Updates the encrypted API key for a provider.
     * The key should already be encrypted before calling this method.
     */
    suspend fun updateApiKey(id: String, apiKeyEncrypted: String) {
        val provider = aiProviderDao.getById(id) ?: return
        aiProviderDao.update(
            provider.copy(
                apiKeyEncrypted = apiKeyEncrypted,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
    
    suspend fun getProviderCount(): Int {
        return aiProviderDao.count()
    }
    
    /**
     * Clears the main AI flag from whichever provider currently has it.
     */
    private suspend fun clearMainAI() {
        val current = aiProviderDao.getMainAI()
        if (current != null) {
            aiProviderDao.update(
                current.copy(isMainAI = false, updatedAt = System.currentTimeMillis())
            )
        }
    }
    
    /**
     * Clears the sub AI flag from whichever provider currently has it.
     */
    private suspend fun clearSubAI() {
        val current = aiProviderDao.getSubAI()
        if (current != null) {
            aiProviderDao.update(
                current.copy(isSubAI = false, updatedAt = System.currentTimeMillis())
            )
        }
    }
}