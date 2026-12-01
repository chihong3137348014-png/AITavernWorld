package com.aitavern.world.data.repository

import com.aitavern.world.data.dao.ChatBranchDao
import com.aitavern.world.data.dao.MessageDao
import com.aitavern.world.data.entity.ChatBranchEntity
import com.aitavern.world.data.entity.MessageEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val messageDao: MessageDao,
    private val chatBranchDao: ChatBranchDao
) {
    
    // ── Message operations ──────────────────────────────────────────────
    
    suspend fun sendMessage(
        worldId: String,
        branchId: String,
        role: String,
        content: String,
        characterId: String? = null,
        parentMessageId: String? = null,
        metadata: String? = null
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            branchId = branchId,
            parentMessageId = parentMessageId,
            role = role,
            characterId = characterId,
            content = content,
            metadata = metadata,
            isDeleted = false,
            createdAt = now,
            updatedAt = now
        )
        messageDao.insert(message)
        return message
    }
    
    suspend fun getMessage(id: String): MessageEntity? {
        return messageDao.getById(id)
    }
    
    fun observeMessage(id: String): Flow<MessageEntity?> {
        return messageDao.observeById(id)
    }
    
    suspend fun getMessages(branchId: String): List<MessageEntity> {
        return messageDao.getByBranch(branchId)
    }
    
    fun observeMessages(branchId: String): Flow<List<MessageEntity>> {
        return messageDao.observeByBranch(branchId)
    }
    
    suspend fun getMessagesByWorld(worldId: String): List<MessageEntity> {
        return messageDao.getByWorldId(worldId)
    }
    
    fun observeMessagesByWorld(worldId: String): Flow<List<MessageEntity>> {
        return messageDao.observeByWorldId(worldId)
    }
    
    suspend fun getChildMessages(parentMessageId: String): List<MessageEntity> {
        return messageDao.getChildren(parentMessageId)
    }
    
    suspend fun getLatestMessages(branchId: String, limit: Int): List<MessageEntity> {
        return messageDao.getLatest(branchId, limit)
    }
    
    suspend fun editMessage(id: String, content: String) {
        messageDao.updateContent(id, content, System.currentTimeMillis())
    }
    
    suspend fun softDelete(id: String) {
        messageDao.softDelete(id)
    }
    
    suspend fun getMessageCountByBranch(branchId: String): Int {
        return messageDao.countByBranch(branchId)
    }
    
    suspend fun getMessageCountByWorld(worldId: String): Int {
        return messageDao.countByWorld(worldId)
    }
    
    // ── Branch operations ───────────────────────────────────────────────
    
    suspend fun createBranch(
        worldId: String,
        name: String,
        parentBranchId: String? = null,
        branchFromMessageId: String? = null,
        isActive: Boolean = true
    ): ChatBranchEntity {
        // If making this the active branch, deactivate other branches first
        if (isActive) {
            deactivateAllBranches(worldId)
        }
        
        val branch = ChatBranchEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            parentBranchId = parentBranchId,
            branchFromMessageId = branchFromMessageId,
            name = name,
            isActive = isActive,
            createdAt = System.currentTimeMillis()
        )
        chatBranchDao.insert(branch)
        return branch
    }
    
    suspend fun getBranch(id: String): ChatBranchEntity? {
        return chatBranchDao.getById(id)
    }
    
    fun observeBranch(id: String): Flow<ChatBranchEntity?> {
        return chatBranchDao.observeById(id)
    }
    
    suspend fun getBranches(worldId: String): List<ChatBranchEntity> {
        return chatBranchDao.getByWorld(worldId)
    }
    
    fun observeBranches(worldId: String): Flow<List<ChatBranchEntity>> {
        return chatBranchDao.observeByWorld(worldId)
    }
    
    suspend fun getActiveBranch(worldId: String): ChatBranchEntity? {
        return chatBranchDao.getActive(worldId)
    }
    
    fun observeActiveBranch(worldId: String): Flow<ChatBranchEntity?> {
        return chatBranchDao.observeActive(worldId)
    }
    
    suspend fun switchBranch(worldId: String, branchId: String) {
        // Deactivate all branches for this world
        deactivateAllBranches(worldId)
        
        // Activate the target branch
        val branch = chatBranchDao.getById(branchId) ?: return
        chatBranchDao.update(branch.copy(isActive = true))
    }
    
    suspend fun deleteBranch(id: String) {
        val branch = chatBranchDao.getById(id)
        if (branch != null) {
            chatBranchDao.delete(branch)
        }
    }
    
    suspend fun getBranchCount(worldId: String): Int {
        return chatBranchDao.countByWorld(worldId)
    }
    
    /**
     * Ensures a world has at least one chat branch, creating a "Main" branch
     * if none exist. Returns the active branch.
     */
    suspend fun ensureActiveBranch(worldId: String): ChatBranchEntity {
        val active = chatBranchDao.getActive(worldId)
        if (active != null) return active
        
        // Check if there are any branches at all
        val branches = chatBranchDao.getByWorld(worldId)
        if (branches.isNotEmpty()) {
            // Activate the first one
            val first = branches.first()
            chatBranchDao.update(first.copy(isActive = true))
            return first.copy(isActive = true)
        }
        
        // Create a default branch
        return createBranch(worldId = worldId, name = "Main", isActive = true)
    }
    
    private suspend fun deactivateAllBranches(worldId: String) {
        val branches = chatBranchDao.getByWorld(worldId)
        for (branch in branches) {
            if (branch.isActive) {
                chatBranchDao.update(branch.copy(isActive = false))
            }
        }
    }
}