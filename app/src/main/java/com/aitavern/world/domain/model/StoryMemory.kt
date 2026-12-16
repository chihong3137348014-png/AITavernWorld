package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class StoryPerson(val key: String, val name: String? = null, val description: String? = null,
    val personality: String? = null, val locationKey: String? = null,
    val state: JsonObject = JsonObject(emptyMap()), val details: Map<String, String> = emptyMap())

@Serializable
data class StoryLocation(val key: String, val name: String? = null, val description: String? = null,
    val parentKey: String? = null)

@Serializable
data class StoryCalendar(val name: String, val date: String, val rules: String? = null)

/** Native protocol v1, a partial update to one message/branch, not a SillyTavern API. */
@Serializable
data class StoryUpdate(val version: Int = 1, val npcs: List<StoryPerson> = emptyList(),
    val locations: List<StoryLocation> = emptyList(), val facts: Map<String, JsonElement> = emptyMap(),
    val events: List<String> = emptyList(), val items: List<StoryItemGain> = emptyList(),
    val calendar: StoryCalendar? = null, val quests: QuestUpdate? = null,
    val relationshipRule: RelationshipRule? = null, val relationships: List<RelationshipChange> = emptyList())

/** Actual new acquisitions in this response; never inferred from a mere mention in prose. */
@Serializable
data class StoryItemGain(val key: String, val name: String, val quantity: Int,
    val description: String = "", val category: String = "", val quality: String = "")

data class StoryItemOrigin(val messageId: String, val quantity: Int, val timestamp: Long)
data class StoryItemStack(val key: String, val name: String, val description: String, val quantity: Int,
    val category: String, val quality: String, val origins: List<StoryItemOrigin>)

data class StoryChronicle(val messageId: String, val text: String, val timestamp: Long, val storyDate: String? = null)
data class StorySnapshot(val people: Map<String, StoryPerson> = emptyMap(),
    val locations: Map<String, StoryLocation> = emptyMap(), val facts: Map<String, JsonElement> = emptyMap(),
    val chronicles: List<StoryChronicle> = emptyList(), val notices: List<String> = emptyList(),
    val items: Map<String, StoryItemStack> = emptyMap(), val calendar: StoryCalendar? = null,
    val relations: RelationshipBook = RelationshipBook())

fun StorySnapshot.itemsGainedIn(messageId: String): List<StoryItemGain> = items.values.mapNotNull { stack ->
    val quantity = stack.origins.filter { it.messageId == messageId }.sumOf { it.quantity }
    if (quantity == 0) null else StoryItemGain(stack.key, stack.name, quantity, stack.description, stack.category, stack.quality)
}
