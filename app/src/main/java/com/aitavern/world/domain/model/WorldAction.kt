package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Represents any structured action that modifies world state.
 * ALL world modifications must go through WorldStateEngine as a WorldAction.
 * No UI, AI, or module can bypass this.
 */
@Serializable
data class WorldAction(
    val id: String,
    val worldId: String,
    val actionType: ActionType,
    val source: ActionSource,
    val payload: Map<String, JsonElement>,
    val timestamp: Long,
    val description: String? = null
)

@Serializable
enum class ActionType {
    CHARACTER_CREATE, CHARACTER_UPDATE, CHARACTER_DELETE,
    CHARACTER_ADD_TO_WORLD, CHARACTER_REMOVE_FROM_WORLD,
    NPC_CREATE, NPC_UPDATE, NPC_DELETE, NPC_MOVE,
    LOCATION_CREATE, LOCATION_UPDATE, LOCATION_DELETE,
    MAP_CREATE, MAP_UPDATE,
    VARIABLE_SET, VARIABLE_INCREMENT, VARIABLE_DECREMENT, VARIABLE_DELETE,
    ITEM_ADD, ITEM_REMOVE,
    CURRENCY_ADD, CURRENCY_DEDUCT,
    PURCHASE, SELL,
    QUEST_CREATE, QUEST_UPDATE, QUEST_COMPLETE, QUEST_FAIL,
    RELATIONSHIP_CHANGE,
    PLAYER_MOVE, CHARACTER_MOVE,
    WORLDBOOK_ENTRY_CREATE, WORLDBOOK_ENTRY_UPDATE, WORLDBOOK_ENTRY_DELETE,
    MEMORY_CREATE, MEMORY_UPDATE, MEMORY_ARCHIVE,
    MODULE_INSTALL, MODULE_UNINSTALL, MODULE_UPDATE, MODULE_ACTION,
    WORLD_RULE_UPDATE, WORLD_STATE_UPDATE,
    STORY_UPDATE, GAMEPLAY, CUSTOM
}

@Serializable
enum class ActionSource {
    USER, AI_MAIN, AI_SUB, MODULE, SYSTEM, IMPORT
}

@Serializable
data class ActionResult(
    val actionId: String,
    val success: Boolean,
    val changes: List<StateChange> = emptyList(),
    val events: List<WorldEvent> = emptyList(),
    val error: String? = null,
    val versionCreated: Int? = null
)

@Serializable
data class StateChange(
    val entityType: String,
    val entityId: String,
    val changeType: ChangeType,
    val field: String? = null,
    val oldValue: JsonElement? = null,
    val newValue: JsonElement? = null
)

@Serializable
enum class ChangeType { CREATE, UPDATE, DELETE }

@Serializable
data class WorldEvent(
    val eventType: String,
    val actorId: String?,
    val actorType: String?,
    val data: Map<String, JsonElement>,
    val displayText: String,
    val displayHtml: String? = null
)
