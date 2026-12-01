package com.aitavern.world.domain.engine.version

import com.aitavern.world.data.entity.MessageEntity
import kotlinx.serialization.json.*
import java.util.UUID

/** Freeze the visible prefix at the selected message; fork records are independent copies. */
object BranchFork {
    fun copyPrefix(messages: List<MessageEntity>, worldId: String, sourceBranch: String, anchor: String,
                   targetBranch: String, newId: () -> String = { UUID.randomUUID().toString() }): List<MessageEntity> {
        require(messages.all { it.worldId == worldId && it.branchId == sourceBranch }) { "来源剧情不属于当前世界或分支" }
        val visible = messages.filterNot { it.isDeleted }
        val index = visible.indexOfFirst { it.id == anchor }
        require(index >= 0) { "分叉点剧情已不存在" }
        val prefix = visible.take(index + 1)
        val ids = prefix.associate { it.id to newId() }
        require(ids.values.distinct().size == ids.size && ids.values.none { key -> prefix.any { it.id == key } }) { "分支消息标识发生冲突" }
        return prefix.map { message ->
            val metadata = message.metadata?.let { runCatching { Json.parseToJsonElement(it) as JsonObject }.getOrNull() }.orEmpty()
            message.copy(id = ids.getValue(message.id), branchId = targetBranch,
                parentMessageId = message.parentMessageId?.let { ids[it] },
                metadata = JsonObject(metadata + ("copiedFromMessageId" to JsonPrimitive(message.id)) +
                    ("peopleOriginId" to (metadata["peopleOriginId"] ?: JsonPrimitive(message.id)))).toString())
        }
    }
}
