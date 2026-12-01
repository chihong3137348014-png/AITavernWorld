package com.aitavern.world.domain.engine.prompt

import com.aitavern.world.data.entity.MessageEntity
import kotlinx.serialization.json.*

/** Stored with the completed reply: prefix copies, soft deletion and rewind share one history. */
object MacroSnapshot {
    const val KEY = "localMacroVariables"
    const val FIRST_PROMPT_MESSAGE = "firstPromptMessageId"
    fun encode(values: Map<String, String>): JsonObject = JsonObject(values.mapValues { JsonPrimitive(it.value) })
    fun read(rows: List<MessageEntity>): Map<String, String> {
        for (row in rows.asReversed()) {
            if (row.isDeleted || row.role != "ASSISTANT") continue
            val metadata = row.metadata?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            val snapshot = metadata?.get(KEY) as? JsonObject ?: continue
            return snapshot.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }.toMap()
        }
        return emptyMap()
    }
}
