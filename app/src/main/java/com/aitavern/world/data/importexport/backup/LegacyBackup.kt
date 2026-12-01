package com.aitavern.world.data.importexport.backup

import com.aitavern.world.data.entity.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class LegacyBackup(
    val version: String,
    val timestamp: Long,
    val world: WorldEntity? = null,
    val worlds: List<WorldEntity>? = null,
    val worldStates: List<WorldStateEntity> = emptyList(),
    val worldVersions: List<WorldVersionEntity> = emptyList(),
    val characters: List<CharacterEntity> = emptyList(),
    val worldCharacters: List<WorldCharacterEntity> = emptyList(),
    val npcs: List<NPCEntity> = emptyList(),
    val locations: List<LocationEntity> = emptyList(),
    val maps: List<MapEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val chatBranches: List<ChatBranchEntity> = emptyList(),
    val memories: List<MemoryEntity> = emptyList(),
    val variables: List<VariableEntity> = emptyList(),
    val events: List<EventEntity> = emptyList(),
    val modules: List<ModuleEntity> = emptyList(),
    val worldModules: List<WorldModuleEntity> = emptyList(),
    val presets: List<PresetEntity> = emptyList(),
    val worldbookEntries: List<WorldbookEntryEntity> = emptyList(),
    val worldbookActivations: List<WorldbookActivationEntity> = emptyList(),
) {
    fun rows(): Map<String, List<JsonObject>> {
        require(version == "1.0" && (world == null) != (worlds == null)) { "旧版星梦备份格式不匹配" }
        return mapOf(
            "worlds" to encodeRows(worlds ?: listOfNotNull(world)),
            "world_states" to encodeRows(worldStates),
            "world_versions" to encodeRows(worldVersions),
            "characters" to encodeRows(characters),
            "world_characters" to encodeRows(worldCharacters),
            "npcs" to encodeRows(npcs),
            "locations" to encodeRows(locations),
            "maps" to encodeRows(maps),
            "messages" to encodeRows(messages),
            "chat_branches" to encodeRows(chatBranches),
            "memories" to encodeRows(memories),
            "variables" to encodeRows(variables),
            "events" to encodeRows(events),
            "modules" to encodeRows(modules),
            "world_modules" to encodeRows(worldModules),
            "presets" to encodeRows(presets),
            "worldbook_entries" to encodeRows(worldbookEntries),
            "worldbook_activations" to encodeRows(worldbookActivations),
        )
    }

    companion object {
        // Old exports omit Kotlin defaults. Restore them before writing database rows.
        internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        private inline fun <reified T> encodeRows(rows: List<T>): List<JsonObject> =
            rows.map { json.encodeToJsonElement(it).jsonObject }

        internal fun storageNames(table: String, columns: Set<String>, row: JsonObject): JsonObject {
            val normalized = row.entries.associate { it.key.filterNot { char -> char == '_' }.lowercase() to it.value }
            return buildJsonObject {
                for (column in columns) {
                    val property = if (table == "worldbook_entries" && column == "group_name") "group" else column
                    val value = row[column] ?: normalized[property.filterNot { it == '_' }.lowercase()]
                    if (value != null) put(column, value)
                }
            }
        }
    }
}
