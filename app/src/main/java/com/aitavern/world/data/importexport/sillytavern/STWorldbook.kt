package com.aitavern.world.data.importexport.sillytavern

import com.aitavern.world.data.entity.WorldbookEntryEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.util.UUID

/**
 * SillyTavern Worldbook / Lorebook format compatibility layer.
 *
 * Import: ST Worldbook JSON -> List<WorldbookEntryEntity>
 * Export: List<WorldbookEntryEntity> -> ST Worldbook JSON
 *
 * The compatibility layer does not limit internal functionality.
 */
@Serializable
data class STWorldbook(
    val entries: Map<String, STWorldbookEntry> = emptyMap(),
    val name: String = "",
    val description: String = "",
    @SerialName("scan_depth")
    val scanDepth: Int = 2,
    @SerialName("token_budget")
    val tokenBudget: Int = 2048,
    @SerialName("recursive_scanning")
    val recursiveScanning: Boolean = false,
    val extensions: JsonObject = buildJsonObject {}
)

@Serializable
data class STWorldbookEntry(
    val uid: Int = 0,
    val key: List<String> = emptyList(),
    val keysecondary: List<String> = emptyList(),
    val comment: String = "",
    val content: String = "",
    val constant: Boolean = false,
    val selective: Boolean = false,
    @SerialName("selectiveLogic")
    val selectiveLogic: Int = 0, // ST 1.18: 0 AND_ANY, 1 NOT_ALL, 2 NOT_ANY, 3 AND_ALL
    @SerialName("addMemo")
    val addMemo: Boolean = true,
    val order: Int = 100,
    val position: Int = 0, // 0 = before char, 1 = after char, 2 = before examples, 3 = after examples, 4 = at depth
    @SerialName("disable")
    val disable: Boolean = false,
    @SerialName("excludeRecursion")
    val excludeRecursion: Boolean = false,
    val probability: Int = 100,
    val depth: Int = 4,
    val group: String = "",
    @SerialName("scanDepth")
    val scanDepth: Int? = null,
    @SerialName("caseSensitive")
    val caseSensitive: Boolean? = null,
    @SerialName("matchWholeWords")
    val matchWholeWords: Boolean? = null,
    @SerialName("useGroupScoring")
    val useGroupScoring: Boolean? = null,
    @SerialName("automationId")
    val automationId: String = "",
    val role: Int? = null,
    val sticky: Int? = null,
    val cooldown: Int? = null,
    val delay: Int? = null,
    val extensions: JsonObject = buildJsonObject {}
)

/**
 * Converter between SillyTavern worldbook and internal format.
 */
object STWorldbookConverter {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; coerceInputValues = true }

    /** Tolerate exported null defaults and scalar/list variants; retain the untouched source below. */
    private fun normalize(document: JsonObject): JsonObject {
        val entries = document["entries"] as? JsonObject ?: throw IllegalArgumentException("世界书 entries 必须是条目对象")
        val booleans = setOf("constant", "selective", "addMemo", "disable", "excludeRecursion", "caseSensitive", "matchWholeWords", "useGroupScoring")
        return JsonObject(document + ("entries" to JsonObject(entries.mapValues { (_, value) ->
            val entry = value as? JsonObject ?: throw IllegalArgumentException("世界书中存在非对象条目，请检查 entries")
            JsonObject(entry.mapValues { (key, raw) ->
                when {
                    raw == JsonNull -> raw
                    key in setOf("key", "keysecondary") && raw is JsonPrimitive -> JsonArray(listOf(JsonPrimitive(raw.content)))
                    key in setOf("key", "keysecondary") && raw is JsonArray -> JsonArray(raw.filter { it != JsonNull })
                    key in booleans && raw is JsonPrimitive -> when (raw.content.lowercase()) {
                        "true", "1" -> JsonPrimitive(true); "false", "0" -> JsonPrimitive(false); else -> raw
                    }
                    else -> raw
                }
            })
        })))
    }

    /**
     * Import a SillyTavern worldbook JSON into a list of WorldbookEntryEntity.
     */
    fun importWorldbook(jsonString: String, worldId: String): List<WorldbookEntryEntity> {
        val original = json.parseToJsonElement(jsonString) as? JsonObject
            ?: throw IllegalArgumentException("世界书必须是 JSON 对象")
        val worldbook = json.decodeFromJsonElement<STWorldbook>(normalize(original))
        val now = System.currentTimeMillis()

        return worldbook.entries.map { (entryKey, entry) ->
            val insertionPos = when (entry.position) {
                0 -> "BEFORE_CHAR"
                1 -> "AFTER_CHAR"
                2 -> "BEFORE_NOTE"
                3 -> "AFTER_NOTE"
                4 -> "AT_DEPTH"
                5 -> "BEFORE_EXAMPLES"
                6 -> "AFTER_EXAMPLES"
                7 -> "OUTLET"
                else -> "BEFORE_CHAR"
            }

            // Preserve the full ST entry for lossless round-trip
            val metadata = buildJsonObject {
                put("st_entry_key", entryKey)
                put("st_original_entry", (original["entries"] as? JsonObject)?.get(entryKey) ?: buildJsonObject {})
                put("st_book_settings", JsonObject(original.filterKeys { it != "entries" }))
                put("st_uid", JsonPrimitive(entry.uid))
                put("st_selective", JsonPrimitive(entry.selective))
                put("st_selectiveLogic", JsonPrimitive(entry.selectiveLogic))
                put("st_probability", JsonPrimitive(entry.probability))
                put("st_group", JsonPrimitive(entry.group))
                put("st_excludeRecursion", JsonPrimitive(entry.excludeRecursion))
                entry.caseSensitive?.let { put("st_caseSensitive", JsonPrimitive(it)) }
                entry.matchWholeWords?.let { put("st_matchWholeWords", JsonPrimitive(it)) }
                entry.sticky?.let { put("st_sticky", JsonPrimitive(it)) }
                entry.cooldown?.let { put("st_cooldown", JsonPrimitive(it)) }
                entry.delay?.let { put("st_delay", JsonPrimitive(it)) }
                entry.role?.let { put("st_role", JsonPrimitive(it)) }
                put("st_extensions", entry.extensions)
            }

            WorldbookEntryEntity(
                id = UUID.randomUUID().toString(),
                worldId = worldId,
                name = entry.comment.ifBlank { "Entry " + entry.uid },
                content = entry.content,
                keys = json.encodeToString(entry.key),
                secondaryKeys = if (entry.keysecondary.isNotEmpty()) {
                    json.encodeToString(entry.keysecondary)
                } else null,
                isConstant = entry.constant,
                priority = entry.order,
                insertionPosition = insertionPos,
                scanDepth = entry.scanDepth ?: worldbook.scanDepth,
                tokenBudget = null,
                isEnabled = !entry.disable,
                metadata = metadata.toString(),
                createdAt = now,
                updatedAt = now
            )
        }
    }

    /**
     * Export WorldbookEntryEntity list to SillyTavern worldbook JSON string.
     */
    fun exportWorldbook(
        entries: List<WorldbookEntryEntity>,
        name: String = "Exported Worldbook",
        description: String = "",
        originalDocument: String? = null
    ): String {
        val stEntries = mutableMapOf<String, STWorldbookEntry>()

        entries.forEachIndexed { index, entry ->
            val keys = try {
                json.decodeFromString<List<String>>(entry.keys)
            } catch (e: Exception) { emptyList() }

            val secondaryKeys = entry.secondaryKeys?.let { sk ->
                try { json.decodeFromString<List<String>>(sk) } catch (e: Exception) { emptyList() }
            } ?: emptyList()

            val position = when (entry.insertionPosition) {
                "BEFORE_CHAR" -> 0
                "AFTER_CHAR" -> 1
                "BEFORE_EXAMPLES" -> 5
                "AFTER_EXAMPLES" -> 6
                "AT_DEPTH" -> 4
                else -> 0
            }

            // Recover ST-specific metadata if available
            val meta = entry.metadata?.let {
                try { json.decodeFromString<JsonObject>(it) } catch (e: Exception) { null }
            }

            stEntries[index.toString()] = STWorldbookEntry(
                uid = meta?.get("st_uid")?.jsonPrimitive?.intOrNull ?: index,
                key = keys,
                keysecondary = secondaryKeys,
                comment = entry.name,
                content = entry.content,
                constant = entry.isConstant,
                selective = meta?.get("st_selective")?.jsonPrimitive?.booleanOrNull ?: secondaryKeys.isNotEmpty(),
                selectiveLogic = meta?.get("st_selectiveLogic")?.jsonPrimitive?.intOrNull ?: 0,
                order = entry.priority,
                position = position,
                disable = !entry.isEnabled,
                depth = entry.scanDepth,
                scanDepth = entry.scanDepth,
                probability = meta?.get("st_probability")?.jsonPrimitive?.intOrNull ?: 100,
                group = meta?.get("st_group")?.jsonPrimitive?.contentOrNull ?: "",
                excludeRecursion = meta?.get("st_excludeRecursion")?.jsonPrimitive?.booleanOrNull ?: false,
                caseSensitive = meta?.get("st_caseSensitive")?.jsonPrimitive?.booleanOrNull,
                matchWholeWords = meta?.get("st_matchWholeWords")?.jsonPrimitive?.booleanOrNull,
                sticky = meta?.get("st_sticky")?.jsonPrimitive?.intOrNull,
                cooldown = meta?.get("st_cooldown")?.jsonPrimitive?.intOrNull,
                delay = meta?.get("st_delay")?.jsonPrimitive?.intOrNull,
                role = meta?.get("st_role")?.jsonPrimitive?.intOrNull
            )
        }

        val worldbook = STWorldbook(
            entries = stEntries,
            name = name,
            description = description
        )

        // Overlay supported edits on raw entries, retaining unknown extension fields and book settings.
        val root = originalDocument?.let { json.parseToJsonElement(it) as? JsonObject }
            ?: entries.firstOrNull()?.metadata?.let {
                (json.parseToJsonElement(it) as? JsonObject)?.get("st_book_settings") as? JsonObject
            } ?: buildJsonObject { put("name", name); put("description", description) }
        val exported = buildJsonObject {
            entries.forEachIndexed { index, entry ->
                val meta = entry.metadata?.let { json.parseToJsonElement(it) as? JsonObject }
                val originalEntry = meta?.get("st_original_entry") as? JsonObject
                val raw = originalEntry.orEmpty().toMutableMap()
                val generated = json.encodeToJsonElement(STWorldbookEntry.serializer(), stEntries.getValue(index.toString())) as JsonObject
                val baseline = originalEntry?.let {
                    val normalized = normalize(buildJsonObject { put("entries", buildJsonObject { put("0", it) }) })["entries"]!!.jsonObject["0"]!!
                    json.encodeToJsonElement(STWorldbookEntry.serializer(), json.decodeFromJsonElement<STWorldbookEntry>(normalized)) as JsonObject
                }
                // Only properties editable in the current entity are changed.
                listOf("uid", "key", "keysecondary", "content", "constant", "order", "disable").forEach { key ->
                    generated[key]?.let { value ->
                        if (originalEntry == null || baseline?.get(key) != value) raw[key] = value
                    }
                }
                val originalComment = (raw["comment"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val originalUid = (raw["uid"] as? JsonPrimitive)?.intOrNull ?: 0
                if (entry.name != originalComment.ifBlank { "Entry $originalUid" }) raw["comment"] = JsonPrimitive(entry.name)
                val originalScan = (raw["scanDepth"] as? JsonPrimitive)?.intOrNull
                    ?: (root["scan_depth"] as? JsonPrimitive)?.intOrNull ?: 2
                if (originalScan != entry.scanDepth) raw["scanDepth"] = JsonPrimitive(entry.scanDepth)
                val pos = when (entry.insertionPosition) {
                    "BEFORE_CHAR" -> 0; "AFTER_CHAR" -> 1; "BEFORE_NOTE" -> 2; "AFTER_NOTE" -> 3
                    "AT_DEPTH" -> 4; "BEFORE_EXAMPLES" -> 5; "AFTER_EXAMPLES" -> 6; "OUTLET" -> 7; else -> 0
                }
                if (originalEntry == null || baseline?.get("position") != JsonPrimitive(pos))
                    raw["position"] = JsonPrimitive(pos)
                put((meta?.get("st_entry_key") as? JsonPrimitive)?.content ?: index.toString(), JsonObject(raw))
            }
        }
        return json.encodeToString(JsonObject.serializer(), JsonObject(root + ("entries" to exported)))
    }
}
