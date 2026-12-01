package com.aitavern.world.data.repository

import com.aitavern.world.data.dao.ChatBranchDao
import com.aitavern.world.data.dao.MessageDao
import com.aitavern.world.domain.engine.worldstate.StoryProjector
import com.aitavern.world.domain.model.StorySnapshot
import com.aitavern.world.domain.model.StoryUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class StoryMemoryRepository @Inject constructor(private val messages: MessageDao, private val branches: ChatBranchDao,
    private val inventory: InventoryRepository) {
    suspend fun load(worldId: String, branchId: String): StorySnapshot {
        require(branches.getById(branchId)?.worldId == worldId) { "聊天分支不属于当前世界" }
        return inventory.load(worldId, branchId).gameplay.story
    }
    suspend fun quests(worldId: String, branchId: String) = inventory.load(worldId, branchId).gameplay.quests
    suspend fun saveEdit(worldId: String, branchId: String, update: StoryUpdate) =
        inventory.saveStoryEdit(worldId, branchId, update)
    fun observe(worldId: String, branchId: String): Flow<StorySnapshot> = inventory.observe(worldId, branchId).map { state ->
        require(state.readError == null) { state.readError.orEmpty() }
        state.gameplay.story
    }
}
