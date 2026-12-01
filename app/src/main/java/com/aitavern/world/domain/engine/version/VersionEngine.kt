package com.aitavern.world.domain.engine.version

import com.aitavern.world.data.dao.*
import com.aitavern.world.data.entity.*
import androidx.room.withTransaction
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Version & Branch Engine - Manages world versioning and branching.
 *
 * Supports:
 * - Snapshot creation
 * - Undo/Redo (via version history)
 * - Version history browsing
 * - Chat branching (parallel timelines)
 * - Branch from any historical state
 *
 * World versions are created automatically by WorldStateEngine.
 * Chat branches are created by user action.
 */
@Singleton
class VersionEngine @Inject constructor(
    private val worldVersionDao: WorldVersionDao,
    private val worldStateDao: WorldStateDao,
    private val chatBranchDao: ChatBranchDao,
    private val messageDao: MessageDao,
    private val worldDao: WorldDao,
    private val database: com.aitavern.world.data.database.AppDatabase
) {
    // ==========================================
    // VERSION HISTORY
    // ==========================================

    /**
     * Get version history for a world, ordered newest first.
     */
    suspend fun getVersionHistory(worldId: String): List<WorldVersionEntity> {
        return worldVersionDao.getByWorld(worldId)
    }

    /**
     * Get a specific version's state data.
     */
    suspend fun getVersionState(versionId: String): WorldStateEntity? {
        val version = worldVersionDao.getById(versionId)
        return version?.worldStateId?.let { worldStateDao.getById(it) }
    }

    /**
     * Get the latest version number for a world.
     */
    suspend fun getLatestVersion(worldId: String): Int {
        return worldVersionDao.getLatestVersionNumber(worldId) ?: 0
    }

    /**
     * Create a named snapshot of the current world state.
     */
    suspend fun createSnapshot(worldId: String, description: String): WorldVersionEntity {
        val latestState = worldStateDao.getLatest(worldId)
        val version = (worldVersionDao.getLatestVersionNumber(worldId) ?: 0) + 1
        val now = System.currentTimeMillis()

        val stateId = latestState?.id ?: run {
            val newStateId = UUID.randomUUID().toString()
            worldStateDao.insert(WorldStateEntity(
                id = newStateId,
                worldId = worldId,
                stateData = "{\"snapshot\": true}",
                version = version,
                createdAt = now
            ))
            newStateId
        }

        val versionEntity = WorldVersionEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            worldStateId = stateId,
            version = version,
            description = "📸 Snapshot: $description",
            createdAt = now,
            createdBy = "USER"
        )
        worldVersionDao.insert(versionEntity)
        return versionEntity
    }

    // ==========================================
    // CHAT BRANCHING (Section 18)
    // ==========================================

    /**
     * Create a new chat branch from a specific message.
     * The original branch and all its messages are preserved.
     */
    suspend fun createBranch(
        worldId: String,
        fromMessageId: String,
        branchName: String
    ): ChatBranchEntity {
        // Find the current branch of the source message
        val sourceMessage = messageDao.getById(fromMessageId) ?: error("分叉点剧情不存在")
        require(sourceMessage.worldId == worldId && !sourceMessage.isDeleted) { "分叉点不属于当前世界或已被删除" }
        val parentBranchId = sourceMessage.branchId
        require(chatBranchDao.getById(parentBranchId)?.worldId == worldId) { "来源分支不属于当前世界" }

        val branch = ChatBranchEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            parentBranchId = parentBranchId,
            branchFromMessageId = fromMessageId,
            name = branchName,
            isActive = true,
            createdAt = System.currentTimeMillis()
        )
        val copies = BranchFork.copyPrefix(messageDao.getByBranch(parentBranchId), worldId, parentBranchId, fromMessageId, branch.id)
        database.withTransaction {
            chatBranchDao.getByWorld(worldId).filter { it.isActive }.forEach { chatBranchDao.update(it.copy(isActive = false)) }
            chatBranchDao.insert(branch)
            messageDao.insertAll(copies)
            copyIllustrations(copies)
        }
        return branch
    }

    /**
     * Get all branches for a world.
     */
    suspend fun getBranches(worldId: String): List<ChatBranchEntity> {
        return chatBranchDao.getByWorld(worldId)
    }

    suspend fun renameBranch(worldId: String, branchId: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 80) { "分支名称需为 1～80 字" }
        require(chatBranchDao.rename(worldId, branchId, trimmed) == 1) { "当前世界中没有这个剧情分支" }
    }

    /**
     * Get the active branch for a world.
     */
    suspend fun getActiveBranch(worldId: String): ChatBranchEntity? {
        return chatBranchDao.getActive(worldId)
    }

    /** Preserve the source timeline; its visible prefix becomes a separate active timeline. */
    suspend fun rewindStory(worldId: String, branchId: String, toStart: Boolean): ChatBranchEntity = database.withTransaction {
        require(worldDao.getById(worldId) != null) { "这个世界已不存在" }
        val source = chatBranchDao.getById(branchId) ?: error("剧情分支已不存在")
        require(source.worldId == worldId) { "剧情分支不属于当前世界" }
        val rows = messageDao.getByBranch(branchId).filterNot { it.isDeleted }
        require(rows.isNotEmpty()) { "已经回到故事起点" }
        val lastAction = rows.indexOfLast { it.role == "USER" }
        val prefix = if (toStart || lastAction < 0) emptyList() else rows.take(lastAction)
        val branch = ChatBranchEntity(id = UUID.randomUUID().toString(), worldId = worldId,
            parentBranchId = source.id, branchFromMessageId = prefix.lastOrNull()?.id,
            name = if (toStart) "重新开始" else "回溯 · ${prefix.count { it.role == "ASSISTANT" }} 段",
            isActive = true, createdAt = System.currentTimeMillis())
        val copies = prefix.lastOrNull()?.let { BranchFork.copyPrefix(rows, worldId, branchId, it.id, branch.id) }.orEmpty()
        chatBranchDao.getByWorld(worldId).filter { it.isActive }.forEach { chatBranchDao.update(it.copy(isActive = false)) }
        chatBranchDao.insert(branch)
        messageDao.insertAll(copies)
        copyIllustrations(copies)
        branch
    }

    private suspend fun copyIllustrations(copies: List<MessageEntity>) {
        val gallery = database.galleryDao()
        for (message in copies) {
            val origin = (com.aitavern.world.domain.engine.worldstate.StoryProjector.metadata(message)["copiedFromMessageId"]
                as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            gallery.insertIllustrations(gallery.illustrations(origin).map { row ->
                row.copy(messageId = message.id, branchId = message.branchId)
            })
        }
    }

    /**
     * Switch the active branch.
     */
    suspend fun switchBranch(worldId: String, branchId: String) {
        val newBranch = chatBranchDao.getById(branchId) ?: error("剧情分支不存在")
        require(newBranch.worldId == worldId) { "剧情分支不属于当前世界" }
        database.withTransaction {
            chatBranchDao.getByWorld(worldId).filter { it.isActive }.forEach { chatBranchDao.update(it.copy(isActive = false)) }
            chatBranchDao.update(newBranch.copy(isActive = true))
        }
    }

    /**
     * Get the message tree for a branch (for branching visualization).
     */
    suspend fun getBranchMessageTree(branchId: String): List<MessageEntity> {
        return messageDao.getByBranch(branchId)
    }

    /**
     * Create a default main branch for a new world.
     */
    suspend fun createMainBranch(worldId: String): ChatBranchEntity {
        val branch = ChatBranchEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            parentBranchId = null,
            branchFromMessageId = null,
            name = "主线",
            isActive = true,
            createdAt = System.currentTimeMillis()
        )
        chatBranchDao.insert(branch)
        return branch
    }

    /**
     * Delete a branch and optionally its messages.
     * The main branch cannot be deleted.
     */
    suspend fun deleteBranch(branchId: String, deleteMessages: Boolean = false) {
        val branch = chatBranchDao.getById(branchId) ?: return

        // Don't delete main branch (no parent)
        if (branch.parentBranchId == null) return

        if (deleteMessages) {
            val messages = messageDao.getByBranch(branchId)
            for (msg in messages) {
                messageDao.delete(msg)
            }
        }

        chatBranchDao.delete(branch)
    }
}
