package com.aitavern.world.data.importexport.sillytavern

import com.aitavern.world.data.entity.CharacterEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.util.UUID

/**
 * SillyTavern Character Card format (V2).
 * Compatible with TavernAI / SillyTavern character card JSON format.
 *
 * Import: ST card -> internal CharacterEntity
 * Export: CharacterEntity -> ST card
 *
 * The original card is retained in sourceJson; imported scripts are data only.
 */
@Serializable
data class STCharacterCard(
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    @SerialName("first_mes")
    val firstMessage: String = "",
    @SerialName("mes_example")
    val exampleDialogue: String = "",
    @SerialName("system_prompt")
    val systemPrompt: String = "",
    @SerialName("post_history_instructions")
    val postHistoryInstructions: String = "",
    @SerialName("creator_notes")
    val creatorNotes: String = "",
    @SerialName("character_version")
    val characterVersion: String = "",
    val tags: List<String> = emptyList(),
    val creator: String = "",
    @SerialName("character_book")
    val characterBook: STCharacterBook? = null,
    val extensions: JsonObject = buildJsonObject {},
    // V2 specific
    val spec: String = "chara_card_v2",
    @SerialName("spec_version")
    val specVersion: String = "2.0",
    val data: STCharacterCardData? = null
)

@Serializable
data class STCharacterCardData(
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    @SerialName("first_mes")
    val firstMessage: String = "",
    @SerialName("mes_example")
    val exampleDialogue: String = "",
    @SerialName("system_prompt")
    val systemPrompt: String = "",
    @SerialName("post_history_instructions")
    val postHistoryInstructions: String = "",
    @SerialName("creator_notes")
    val creatorNotes: String = "",
    @SerialName("character_version")
    val characterVersion: String = "",
    val tags: List<String> = emptyList(),
    val creator: String = "",
    @SerialName("character_book")
    val characterBook: STCharacterBook? = null,
    val extensions: JsonObject = buildJsonObject {}
)

@Serializable
data class STCharacterBook(
    val name: String = "",
    val description: String = "",
    @SerialName("scan_depth")
    val scanDepth: Int = 2,
    @SerialName("token_budget")
    val tokenBudget: Int = 2048,
    @SerialName("recursive_scanning")
    val recursiveScanning: Boolean = false,
    val entries: List<STWorldInfoEntry> = emptyList(),
    val extensions: JsonObject = buildJsonObject {}
)

@Serializable
data class STWorldInfoEntry(
    val uid: Int = 0,
    val keys: List<String> = emptyList(),
    @SerialName("secondary_keys")
    val secondaryKeys: List<String> = emptyList(),
    val comment: String = "",
    val content: String = "",
    val constant: Boolean = false,
    val selective: Boolean = false,
    @SerialName("insertion_order")
    val insertionOrder: Int = 100,
    val enabled: Boolean = true,
    val position: String = "before_char",
    @SerialName("use_regex")
    val useRegex: Boolean = false,
    val extensions: JsonObject = buildJsonObject {}
)

/**
 * Converter between SillyTavern format and internal format.
 */
object STCharacterConverter {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    /**
     * Import a SillyTavern character card JSON string into a CharacterEntity.
     */
    fun importCharacterCard(jsonString: String): CharacterEntity {
        val source = json.parseToJsonElement(jsonString) as? JsonObject
            ?: throw IllegalArgumentException("人物卡必须是 JSON 对象")
        val body = body(source)
        val now = System.currentTimeMillis()
        val name = body.text("name")
        require(name.isNotBlank()) { "人物卡缺少人物名称" }
        val book = body["character_book"]?.takeIf { it != JsonNull }
        require(book == null || book is JsonObject) { "人物卡世界书必须是 JSON 对象" }
        return CharacterEntity(
            id = UUID.randomUUID().toString(), name = name,
            description = body.text("description"), personality = body.text("personality"),
            scenario = body.text("scenario"), firstMessage = body.text("first_mes"),
            exampleDialogue = body.text("mes_example"),
            systemPrompt = body.text("system_prompt").takeIf { it.isNotBlank() },
            characterBook = book?.toString(), tags = tags(body).joinToString(","),
            avatarPath = null, createdAt = now, updatedAt = now, sourceJson = jsonString,
        )
    }

    /** Preserve the input format and untouched fields; overlay only editable changes. */
    fun exportCharacterCard(character: CharacterEntity): String {
        val original = character.sourceJson?.let { json.parseToJsonElement(it) as? JsonObject
            ?: throw IllegalArgumentException("人物卡原件损坏，不能导出") }
        val originalBody = original?.let(::body)
        val values = linkedMapOf<String, JsonElement>(
            "name" to JsonPrimitive(character.name), "description" to JsonPrimitive(character.description),
            "personality" to JsonPrimitive(character.personality), "scenario" to JsonPrimitive(character.scenario),
            "first_mes" to JsonPrimitive(character.firstMessage), "mes_example" to JsonPrimitive(character.exampleDialogue),
            "system_prompt" to JsonPrimitive(character.systemPrompt.orEmpty()),
            "tags" to JsonArray(character.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map(::JsonPrimitive)),
            "character_book" to (character.characterBook?.let {
                json.parseToJsonElement(it) as? JsonObject ?: throw IllegalArgumentException("人物世界书损坏，不能导出")
            } ?: JsonNull),
        )
        val updated = originalBody.orEmpty().toMutableMap()
        val changed = mutableSetOf<String>()
        for ((key, value) in values) {
            val same = if (originalBody == null) false else when (key) {
                "tags" -> tags(originalBody).joinToString(",") == character.tags
                "system_prompt" -> originalBody.text(key).takeIf { it.isNotBlank() } == character.systemPrompt
                "character_book" -> (originalBody[key] ?: JsonNull) == value
                else -> originalBody.text(key) == value.jsonPrimitive.content
            }
            if (!same) { updated[key] = value; changed += key }
        }
        val output = if (original == null) buildJsonObject {
            put("spec", "chara_card_v2"); put("spec_version", "2.0"); put("data", JsonObject(updated))
        } else if (original["data"] is JsonObject) {
            val root = original.toMutableMap()
            root["data"] = JsonObject(updated)
            // ST can retain flat mirrors; update existing mirrors only for edited fields.
            for (key in changed) if (root.containsKey(key)) root[key] = values.getValue(key)
            JsonObject(root)
        } else JsonObject(updated)
        return json.encodeToString(JsonObject.serializer(), output)
    }

    private fun body(source: JsonObject): JsonObject {
        val spec = source.text("spec")
        require(spec.isEmpty() || spec == "chara_card_v2" || spec == "chara_card_v3") { "尚未支持的人物卡格式：$spec" }
        if (spec.isNotEmpty()) return source["data"] as? JsonObject
            ?: throw IllegalArgumentException("V2/V3 人物卡缺少 data 对象")
        return source["data"] as? JsonObject ?: source
    }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun tags(body: JsonObject): List<String> = (body["tags"] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content
    }
}
