package com.aitavern.world.data.importexport.sillytavern

import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.WorldCharacterEntity
import com.aitavern.world.data.entity.WorldbookEntryEntity
import kotlinx.serialization.json.*
import kotlinx.serialization.encodeToString
import java.security.MessageDigest
import java.util.UUID

/** Native projection of ST 1.18.0 convertCharacterBook; original card is never changed. */
object STCharacterBookConverter {
    internal const val EDITABLE_BOOK_BINDING = "editableCardBookId"
    internal const val EDITABLE_BOOK_ENTRY = "st_editable_card_book"

    internal fun bindingSettings(binding: WorldCharacterEntity): JsonObject? =
        runCatching { Json.parseToJsonElement(binding.instanceData) as? JsonObject }.getOrNull()

    internal fun activeEditableBooks(bindings: List<WorldCharacterEntity>): Set<String> =
        bindings.asSequence().filter { it.isActive }.mapNotNull(::bindingSettings)
            .filter { it["characterBookEnabled"] != JsonPrimitive(false) }
            .mapNotNull { (it[EDITABLE_BOOK_BINDING] as? JsonPrimitive)?.contentOrNull }.toSet()

    internal fun visibleEntries(rows: List<WorldbookEntryEntity>, activeBooks: Set<String>): List<WorldbookEntryEntity> =
        rows.filter { row ->
            val owner = row.metadata?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?.get(EDITABLE_BOOK_ENTRY) as? JsonPrimitive
            owner == null || owner.contentOrNull in activeBooks
        }
    /** Only deduplicate identical projections from the same sorted source; ordinary cards keep their identities. */
    fun sortedSourceKey(entry: WorldbookEntryEntity): String {
        val metadata = entry.metadata?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return entry.id
        val original = metadata["st_card_original_entry"] as? JsonObject ?: return entry.id
        val provenance = (original["extensions"] as? JsonObject)?.get("x_app_sort") as? JsonObject ?: return entry.id
        val source = JsonObject(original.filterKeys { it != "id" })
        val current = entry.copy(id = "", name = "", metadata = null, createdAt = 0, updatedAt = 0)
        val bytes = (provenance.toString() + source + Json.encodeToString(current)).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return "sorted:$digest"
    }
    fun withEnabled(instanceData: String, enabled: Boolean): String {
        val data = Json.parseToJsonElement(instanceData) as? JsonObject
            ?: throw IllegalArgumentException("人物在世界内的设置格式错误")
        return JsonObject(data + ("characterBookEnabled" to JsonPrimitive(enabled))).toString()
    }

    private val aliases = mapOf(
        "excludeRecursion" to "exclude_recursion", "preventRecursion" to "prevent_recursion",
        "delayUntilRecursion" to "delay_until_recursion", "displayIndex" to "display_index",
        "outletName" to "outlet_name", "groupOverride" to "group_override", "groupWeight" to "group_weight",
        "scanDepth" to "scan_depth", "caseSensitive" to "case_sensitive", "matchWholeWords" to "match_whole_words",
        "useGroupScoring" to "use_group_scoring", "automationId" to "automation_id", "ignoreBudget" to "ignore_budget",
        "matchPersonaDescription" to "match_persona_description", "matchCharacterDescription" to "match_character_description",
        "matchCharacterPersonality" to "match_character_personality", "matchCharacterDepthPrompt" to "match_character_depth_prompt",
        "matchScenario" to "match_scenario", "matchCreatorNotes" to "match_creator_notes",
    )

    fun convert(character: CharacterEntity, worldId: String, bindingKey: String = character.id): List<WorldbookEntryEntity> {
        val source = character.characterBook ?: return emptyList()
        val book = Json.parseToJsonElement(source) as? JsonObject
            ?: throw IllegalArgumentException("人物「${character.name}」的随卡世界书不是 JSON 对象")
        val entries = when (val stored = book["entries"]) {
            is JsonArray -> stored.mapIndexed { index, entry -> index.toString() to entry }
            is JsonObject -> stored.entries.map { (key, entry) -> key to entry }
            else -> throw IllegalArgumentException("人物「${character.name}」的随卡世界书缺少条目列表")
        }
        val keys = mutableSetOf<String>()
        return entries.mapIndexed { index, (sourceKey, element) ->
            val entry = element as? JsonObject ?: throw IllegalArgumentException("随卡世界书第 ${index + 1} 条格式错误")
            val id = (entry["id"] as? JsonPrimitive)?.contentOrNull ?: sourceKey
            require(keys.add(id)) { "人物「${character.name}」的随卡世界书条目 ID 重复：$id" }
            val converted = worldbookEntry(entry, index, legacy = character.sourceJson == null)
            val root = JsonObject(book.filterKeys { it != "entries" } + ("entries" to buildJsonObject { put(id, converted) }))
            val imported = STWorldbookConverter.importWorldbook(root.toString(), worldId).single()
            val metadata = Json.parseToJsonElement(imported.metadata!!).jsonObject.toMutableMap()
            metadata["st_card_owner_id"] = JsonPrimitive(character.id)
            metadata["st_card_owner_name"] = JsonPrimitive(character.name)
            metadata["st_card_original_entry"] = entry
            metadata["st_card_binding_key"] = JsonPrimitive(bindingKey)
            imported.copy(id = UUID.nameUUIDFromBytes("card-book\u0000$worldId\u0000$bindingKey\u0000$id".toByteArray(Charsets.UTF_8)).toString(),
                name = "${character.name} · ${imported.name}", metadata = JsonObject(metadata).toString(),
                createdAt = 0, updatedAt = 0)
        }
    }

    fun toLibraryWorldbook(character: CharacterEntity): String {
        val source = Json.parseToJsonElement(requireNotNull(character.sourceJson)).jsonObject
        val card = source["data"] as? JsonObject ?: source
        val book = character.characterBook?.let { Json.parseToJsonElement(it).jsonObject }.orEmpty()
        val embedded = when (val entries = book["entries"]) {
            is JsonArray -> entries
            is JsonObject -> entries.values.toList()
            null, JsonNull -> emptyList()
            else -> error("随卡世界书条目格式不正确")
        }
        val entries = buildJsonObject {
            val fields = linkedMapOf("description" to "卡片描述", "personality" to "性格", "scenario" to "世界场景",
                "system_prompt" to "系统设定", "post_history_instructions" to "后置设定",
                "mes_example" to "对话示例", "creator_notes" to "作者说明", "first_mes" to "开场")
            fields.entries.forEachIndexed { index, (key, label) ->
                val content = (card[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (content.isNotBlank()) put("card:$key", buildJsonObject {
                    put("uid", embedded.size + index)
                    put("comment", label)
                    put("content", content)
                    put("constant", true)
                    put("disable", key == "first_mes" || key == "creator_notes")
                })
            }
            (card["alternate_greetings"] as? JsonArray).orEmpty().forEachIndexed { index, greeting ->
                val content = (greeting as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (content.isNotBlank()) put("card:greeting:$index", buildJsonObject {
                    put("uid", embedded.size + fields.size + index)
                    put("comment", "备用开场 ${index + 1}")
                    put("content", content)
                    put("disable", true)
                })
            }
            embedded.forEachIndexed { index, item ->
                val entry = item as? JsonObject ?: error("随卡世界书第 ${index + 1} 条格式错误")
                val converted = worldbookEntry(entry, index, legacy = false)
                val label = (entry["comment"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    .ifBlank { (entry["name"] as? JsonPrimitive)?.contentOrNull.orEmpty() }
                    .ifBlank { "条目 ${index + 1}" }
                put("entry:$index", JsonObject(entry + converted + ("comment" to JsonPrimitive(label))))
            }
        }
        return JsonObject(book + mapOf("name" to JsonPrimitive(character.name), "entries" to entries)).toString()
    }

    private fun worldbookEntry(entry: JsonObject, index: Int, legacy: Boolean): JsonObject {
        val extensions = entry["extensions"] as? JsonObject ?: buildJsonObject {}
        return buildJsonObject {
            put("uid", (entry["id"] as? JsonPrimitive)?.intOrNull ?: index)
            put("key", entry["keys"] ?: entry["key"] ?: JsonArray(emptyList()))
            put("keysecondary", entry["secondary_keys"] ?: entry["keysecondary"] ?: JsonArray(emptyList()))
            put("comment", entry["comment"] ?: entry["name"] ?: JsonPrimitive(""))
            put("content", entry["content"] ?: JsonPrimitive(""))
            put("constant", entry["constant"] ?: JsonPrimitive(false))
            put("selective", entry["selective"] ?: JsonPrimitive(false))
            put("order", entry["insertion_order"] ?: entry["order"] ?: JsonPrimitive(100))
            // Pre-v4 DTO storage omitted default enabled=true / position=before_char.
            val enabled = (entry["enabled"] as? JsonPrimitive)?.booleanOrNull
                ?: (entry["disable"] as? JsonPrimitive)?.booleanOrNull?.not()
                ?: (legacy && !entry.containsKey("enabled"))
            put("disable", !enabled)
            put("position", extensions["position"]?.takeIf { it != JsonNull }
                ?: (entry["position"] as? JsonPrimitive)?.intOrNull?.let(::JsonPrimitive)
                ?: JsonPrimitive(if ((entry["position"] as? JsonPrimitive)?.contentOrNull == "before_char" ||
                    legacy && !entry.containsKey("position")) 0 else 1))
            for ((target, key) in aliases) extensions[key]?.takeIf { it != JsonNull }?.let { put(target, it) }
            for (key in listOf("probability", "useProbability", "depth", "selectiveLogic", "group", "role",
                "vectorized", "sticky", "cooldown", "delay", "triggers"))
                (extensions[key] ?: entry[key])?.takeIf { it != JsonNull }?.let { put(key, it) }
            val useProbability = extensions["useProbability"] ?: entry["useProbability"]
            if (useProbability == null || useProbability == JsonNull) put("useProbability", true)
            put("extensions", extensions)
        }
    }

    /** Active world membership determines the available cards; no persistent duplicate lore rows. */
    fun boundEntries(worldId: String, bindings: List<WorldCharacterEntity>, characters: List<CharacterEntity>): List<WorldbookEntryEntity> {
        require(bindings.all { it.worldId == worldId }) { "人物绑定不属于当前世界" }
        val byId = characters.associateBy { it.id }
        return bindings.filter { it.isActive }.flatMap { binding ->
            val character = byId[binding.characterId] ?: return@flatMap emptyList()
            if (character.characterBook == null) return@flatMap emptyList()
            val data = Json.parseToJsonElement(binding.instanceData) as? JsonObject
                ?: throw IllegalArgumentException("人物在世界内的设置格式错误")
            if (EDITABLE_BOOK_BINDING in data) return@flatMap emptyList()
            if ((data["characterBookEnabled"] as? JsonPrimitive)?.booleanOrNull == false) return@flatMap emptyList()
            convert(character, worldId, "${binding.id}:${binding.updatedAt}")
        }
    }
}
