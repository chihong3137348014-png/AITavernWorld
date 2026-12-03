package com.aitavern.world.domain.engine.worldbook

import com.aitavern.world.data.entity.WorldbookEntryEntity
import kotlinx.serialization.json.*
import java.security.MessageDigest
import kotlin.random.Random

/** A single branch scan; never shared between chats or retained in the engine. */
class WorldbookScanSession(
    val messageCount: Int,
    previousEffects: JsonObject = buildJsonObject {},
    val currentAlreadyInHistory: Boolean = true,
    val random: Random = Random.Default,
    val macroValues: Map<String, String> = emptyMap(),
    val ownerMacroValues: Map<String, Map<String, String>> = emptyMap(),
    val localMacroVariables: Map<String, String> = emptyMap(),
    val macros: com.aitavern.world.domain.engine.prompt.PresetMacroSession? = null,
    val editableCardBooks: Set<String> = emptySet(),
    val templateVariables: JsonObject? = null,
) {
    private val effects = previousEffects.toMutableMap()
    private val sticky = mutableSetOf<String>()
    private val cooldown = mutableSetOf<String>()
    val snapshot: JsonObject get() = JsonObject(effects)
    var omittedBudgetTokens: Int = 0
        private set

    internal fun recordBudgetOmission(tokens: Int) {
        omittedBudgetTokens += tokens
    }

    internal fun prepare(entries: List<WorldbookEntryEntity>, raw: (WorldbookEntryEntity) -> JsonObject) {
        val byId = entries.associateBy { it.id }
        for (type in listOf("sticky", "cooldown")) {
            val updated = ((effects[type] as? JsonObject).orEmpty()).toMutableMap()
            for ((id, value) in updated.toMap()) {
                val effect = value as? JsonObject
                val start = (effect?.get("start") as? JsonPrimitive)?.intOrNull
                val end = (effect?.get("end") as? JsonPrimitive)?.longOrNull
                val protected = (effect?.get("protected") as? JsonPrimitive)?.booleanOrNull == true
                val entry = byId[id]
                val duration = entry?.let { (raw(it)[type] as? JsonPrimitive)?.intOrNull } ?: 0
                val hash = (effect?.get("hash") as? JsonPrimitive)?.contentOrNull
                if (start == null || end == null || (messageCount <= start && !protected) ||
                    (entry != null && (duration <= 0 || hash != fingerprint(entry)))) {
                    updated.remove(id)
                    continue
                }
                if (messageCount >= end) {
                    updated.remove(id)
                    if (type == "sticky" && entry != null) {
                        val length = (raw(entry)["cooldown"] as? JsonPrimitive)?.intOrNull ?: 0
                        if (length > 0) {
                            val next = (effects["cooldown"] as? JsonObject).orEmpty().toMutableMap()
                            next[id] = effect(entry, length, true)
                            effects["cooldown"] = JsonObject(next)
                        }
                    }
                } else if (entry != null) {
                    (if (type == "sticky") sticky else cooldown).add(id)
                }
            }
            effects[type] = JsonObject(updated)
        }
    }

    internal fun isSticky(entry: WorldbookEntryEntity) = entry.id in sticky
    internal fun isCooling(entry: WorldbookEntryEntity) = entry.id in cooldown

    internal fun activate(entries: List<WorldbookEntryEntity>, raw: (WorldbookEntryEntity) -> JsonObject) {
        for (type in listOf("sticky", "cooldown")) {
            val updated = (effects[type] as? JsonObject).orEmpty().toMutableMap()
            for (entry in entries) {
                val length = (raw(entry)[type] as? JsonPrimitive)?.intOrNull ?: 0
                if (length > 0 && !updated.containsKey(entry.id)) updated[entry.id] = effect(entry, length, false)
            }
            effects[type] = JsonObject(updated)
        }
    }

    private fun effect(entry: WorldbookEntryEntity, duration: Int, protected: Boolean) = buildJsonObject {
        put("hash", fingerprint(entry)); put("start", messageCount)
        put("end", messageCount.toLong() + duration); put("protected", protected)
    }

    private fun fingerprint(entry: WorldbookEntryEntity): String {
        val text = listOf(entry.content, entry.keys, entry.secondaryKeys, entry.priority,
            entry.scanDepth, entry.isConstant, entry.insertionPosition, entry.tokenBudget, entry.metadata).joinToString("\u0000")
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    companion object { const val METADATA_KEY = "worldbookTimedEffects" }
}
