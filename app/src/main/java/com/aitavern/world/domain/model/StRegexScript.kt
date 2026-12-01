package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * SillyTavern compatible regex script, mirrored from
 * D:/SillyTavern/public/scripts/extensions/regex/engine.js (ST 1.18.0).
 *
 * The rule is stored as data. Nothing here executes script content; only the
 * find pattern is compiled by the host regex engine and the replacement text is
 * inserted literally.
 */
@Serializable
data class StRegexScript(
    val id: String = "",
    val scriptName: String = "",
    val findRegex: String = "",
    val replaceString: String = "",
    val trimStrings: List<String> = emptyList(),
    val placement: List<Int> = listOf(2),
    val disabled: Boolean = false,
    val markdownOnly: Boolean = false,
    val promptOnly: Boolean = false,
    val runOnEdit: Boolean = true,
    val minDepth: Int? = null,
    val maxDepth: Int? = null,
    val substituteRegex: Int = 0,
    val order: Int? = null
) {
    /** ST regex_placement values used by this application. */
    companion object {
        const val USER_INPUT = 1
        const val AI_OUTPUT = 2
        const val WORLD_INFO = 5
    }

    fun validate() {
        require(id.length <= 120) { "正则标识过长" }
        require(scriptName.length <= 200) { "正则名称过长" }
        require(findRegex.length <= 20000) { "正则匹配式过长" }
        require(replaceString.length <= 400000) { "正则替换内容过长" }
        require(trimStrings.size <= 64) { "正则裁剪标记过多" }
        require(placement.all { it in 1..6 }) { "正则生效位置无效" }
        require(substituteRegex in 0..2) { "正则参数替换方式无效" }
    }
}

/** A regex rule that carries its owning world/scope for persistence and audit. */
@Serializable
data class StRegexRule(
    val id: String,
    val name: String,
    val script: StRegexScript,
    val source: String = "CHARACTER",
    val sourceId: String = "",
    val enabled: Boolean = true
) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 120) { "正则规则标识无效" }
        require(name.isNotBlank() && name.length <= 200) { "正则规则名称须为 1–200 字" }
        script.validate()
    }
}

/**
 * Reads regex scripts out of an imported card's original JSON.
 * Only data is read; script bodies are never evaluated here.
 */
object StRegexReader {

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /**
     * Extracts extensions.regex_scripts from a card's original JSON.
     *
     * SillyTavern cards carry the payload under "data" (v2/v3 spec) and some
     * legacy exports keep it at the top level, so both are checked.
     */
    fun readScripts(sourceJson: String?): List<StRegexScript> {
        if (sourceJson.isNullOrBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(sourceJson) }.getOrNull() as? JsonObject ?: return emptyList()
        return readScripts(root)
    }

    fun readScripts(root: JsonObject): List<StRegexScript> {
        val data = root["data"] as? JsonObject
        val extensions = data?.get("extensions") as? JsonObject
            ?: root["extensions"] as? JsonObject
            ?: return emptyList()
        val list = extensions["regex_scripts"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            runCatching { obj.toScript() }.getOrNull()
        }
    }

    private fun JsonObject.toScript(): StRegexScript {
        fun str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        fun bool(key: String, fallback: Boolean): Boolean =
            (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: fallback
        fun int(key: String): Int? = str(key)?.trim()?.toIntOrNull()
        fun list(key: String): List<Int> = (this[key] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull() }
            ?: emptyList()
        fun strings(key: String): List<String> = (this[key] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?: emptyList()
        return StRegexScript(
            id = str("id").orEmpty(),
            scriptName = str("scriptName") ?: str("name").orEmpty(),
            findRegex = str("findRegex") ?: str("find").orEmpty(),
            replaceString = str("replaceString") ?: str("replace").orEmpty(),
            trimStrings = strings("trimStrings"),
            placement = if (containsKey("placement")) list("placement") else listOf(2),
            disabled = bool("disabled", false),
            markdownOnly = bool("markdownOnly", false),
            promptOnly = bool("promptOnly", false),
            runOnEdit = bool("runOnEdit", true),
            minDepth = int("minDepth"),
            maxDepth = int("maxDepth"),
            substituteRegex = int("substituteRegex") ?: 0
        )
    }

}
