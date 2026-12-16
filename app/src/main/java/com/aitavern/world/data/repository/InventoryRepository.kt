package com.aitavern.world.data.repository

import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.domain.engine.shop.ShopState
import com.aitavern.world.domain.engine.worldstate.GameplayProjector
import com.aitavern.world.domain.engine.worldstate.StoryProjector
import com.aitavern.world.data.entity.VariableEntity
import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

/** Global stored inventory is retained; story acquisitions are projected from the selected branch. */
class InventoryRepository @Inject constructor(private val database: AppDatabase) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun saveStoryEdit(worldId: String, branchId: String, update: StoryUpdate) = database.withTransaction {
        require(update.items.isEmpty() && update.events.isEmpty() && update.quests == null) { "档案编辑只保存人物、地点、事实或日历" }
        val current = load(worldId, branchId)
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        StoryProjector.apply(current.gameplay.story, update, id, now, manual = true, strictRelations = true)
        val metadata = buildJsonObject {
            put("storyUpdates", JsonArray(listOf(json.encodeToJsonElement(StoryUpdate.serializer(), update))))
        }.toString()
        database.messageDao().insert(MessageEntity(id, worldId, branchId, role = "STORY_EDIT",
            content = "", metadata = metadata, createdAt = now, updatedAt = now))
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(worldId: String, branchId: String? = null): Flow<InventoryState> {
        val explicit = branchId?.takeIf(String::isNotBlank)
        val branches = if (explicit == null) database.chatBranchDao().observeActive(worldId) else database.chatBranchDao().observeById(explicit)
        return combine(database.worldDao().observeById(worldId), branches) { world, branch ->
            require(world != null) { "这个世界已不存在" }
            require((explicit == null || branch != null) && (branch == null || branch.worldId == worldId)) { "聊天分支不属于当前世界" }
            branch
        }.flatMapLatest { branch ->
            val messages = branch?.let { database.messageDao().observeByBranch(it.id) } ?: flowOf(emptyList<MessageEntity>())
            combine(database.variableDao().observeByWorldId(worldId), database.worldModuleDao().observeByWorld(worldId), messages) { variables, modules, rows ->
                require(rows.all { it.worldId == worldId && it.branchId == branch?.id }) { "物品来源不属于当前世界或分支" }
                project(variables, modules, rows, branch?.id, branch?.name.orEmpty())
            }
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(InventoryState(readError = "背包数据暂时无法读取：${error.message}"))
        }
    }

    suspend fun load(worldId: String, branchId: String, beforeMessageId: String? = null): InventoryState {
        require(database.worldDao().getById(worldId) != null) { "世界已不存在" }
        val branch = database.chatBranchDao().getById(branchId)
        require(branch?.worldId == worldId) { "聊天分支不属于当前世界" }
        val all = database.messageDao().getByBranch(branchId)
        val rows = if (beforeMessageId == null) all else {
            val index = all.indexOfFirst { it.id == beforeMessageId }
            require(index >= 0) { "来源剧情已不存在" }; all.take(index)
        }
        require(rows.all { it.worldId == worldId && it.branchId == branchId }) { "物品来源不属于当前世界或分支" }
        return project(database.variableDao().getByWorldId(worldId), database.worldModuleDao().getByWorld(worldId), rows, branchId, branch!!.name)
    }

    private fun project(variables: List<VariableEntity>, modules: List<WorldModuleEntity>, rows: List<MessageEntity>, branchId: String?, branchName: String): InventoryState {
                val wallet = variables.find { it.name == "player.gold" }
                val balance = wallet?.value?.toDoubleOrNull() ?: if (wallet == null) 0.0 else error("金币数据无法读取")
                require(balance.isFinite()) { "金币数据无效" }
                val row = variables.find { it.name == "player.inventory" }
                val ids = row?.value?.let { json.decodeFromString<List<String>>(it) }.orEmpty()
                val receipts = row?.metadata?.let { runCatching { json.parseToJsonElement(it).jsonObject["catalog"] as? JsonObject }.getOrNull() }.orEmpty()
                val catalog = modules.flatMap { runCatching { json.decodeFromString<ShopState>(it.state).items }.getOrDefault(emptyList()) }.associateBy { it.id }
                val base = ids.groupingBy { it }.eachCount().map { (id, count) ->
                    val receipt = receipts[id] as? JsonObject
                    OwnedItem("stored:$id", (receipt?.get("name") as? JsonPrimitive)?.contentOrNull ?: catalog[id]?.name ?: id,
                        (receipt?.get("description") as? JsonPrimitive)?.contentOrNull ?: catalog[id]?.description.orEmpty(), count)
                }
                val gameplay = GameplayProjector.project(rows, base)
                val chapters = rows.filter { it.role == "ASSISTANT" }.mapIndexed { index, message -> message.id to index + 1 }.toMap()
                val byId = rows.associateBy { it.id }
                val items = gameplay.items.map { owned -> owned.copy(origins = owned.origins.map { origin ->
                    origin.copy(chapter = chapters[origin.messageId] ?: 0, excerpt = byId[origin.messageId]?.content.orEmpty().take(360))
                }) }
                return InventoryState(balance, items, branchId = branchId, branchName = branchName, gameplay = gameplay.copy(items = items))
    }
}
