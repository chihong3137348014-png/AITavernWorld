package com.aitavern.world.domain.model

import com.aitavern.world.data.entity.CharacterEntity
import kotlinx.serialization.json.*

/** Editable facts retained in the card extension and mirrored into its ordinary prompt description. */
object CharacterProfile {
    val fields = linkedMapOf("alias" to "别名与称呼", "age" to "年龄", "race" to "种族", "identity" to "身份",
        "occupation" to "职业", "appearance" to "外貌", "clothing" to "当前衣着", "history" to "成长与经历",
        "family" to "家人与亲友", "relationships" to "关系网", "likes" to "喜好", "dislikes" to "厌恶与禁忌",
        "values" to "价值观", "goals" to "目标", "motives" to "动机", "secrets" to "秘密",
        "abilities" to "能力与专长", "limits" to "弱点与限制", "speech" to "说话习惯", "behavior" to "行为习惯",
        "memories" to "重要记忆", "extra" to "世界专属资料")
    private const val KEY = "xingmeng_profile"
    private const val TEXT_KEY = "xingmeng_profile_text"
    private const val CUSTOM_PREFIX = "custom:"
    fun customKey(label: String) = "$CUSTOM_PREFIX$label"
    fun label(key: String) = fields[key] ?: key.removePrefix(CUSTOM_PREFIX)
    fun labels(values: Map<String, String>) = values.keys.filterNot(fields::containsKey).associateWith(::label) + fields
    private fun root(character: CharacterEntity) = character.sourceJson?.let { Json.parseToJsonElement(it) as? JsonObject }
        ?: buildJsonObject { put("spec", "chara_card_v2"); put("spec_version", "2.0"); put("data", buildJsonObject {}) }
    private fun body(root: JsonObject) = root["data"] as? JsonObject ?: root
    fun read(character: CharacterEntity): Map<String, String> =
        (((body(root(character))["extensions"] as? JsonObject)?.get(KEY)) as? JsonObject).orEmpty()
            .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }.toMap()
    fun plainDescription(character: CharacterEntity): String {
        val previous = ((body(root(character))["extensions"] as? JsonObject)?.get(TEXT_KEY) as? JsonPrimitive)?.contentOrNull.orEmpty()
        return if (previous.isNotEmpty() && character.description.endsWith(previous)) character.description.removeSuffix(previous).trimEnd() else character.description
    }
    fun apply(character: CharacterEntity, values: Map<String, String>): CharacterEntity {
        require(values.values.all { it.length <= 24000 }) { "人物资料单项不能超过24000字" }
        val root = root(character); val body = body(root)
        val extensions = (body["extensions"] as? JsonObject).orEmpty().toMutableMap()
        val merged = read(character) + values
        val text = merged.filterValues { it.isNotBlank() }.entries.joinToString("\n") { (key, value) -> "${label(key)}：$value" }
            .let { if (it.isEmpty()) "" else "\n\n【人物详细档案】\n$it" }
        extensions[KEY] = JsonObject(merged.mapValues { JsonPrimitive(it.value) })
        extensions[TEXT_KEY] = JsonPrimitive(text)
        val updatedBody = JsonObject(body + ("extensions" to JsonObject(extensions)))
        val source = if (root["data"] is JsonObject) JsonObject(root + ("data" to updatedBody)) else updatedBody
        return character.copy(description = plainDescription(character) + text, sourceJson = source.toString())
    }
}
