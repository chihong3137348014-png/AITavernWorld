package com.aitavern.world.data.importexport

import kotlinx.serialization.json.*
import com.aitavern.world.domain.engine.prompt.PresetMacroSession
import com.aitavern.world.domain.engine.prompt.MacroEnvironment
import com.aitavern.world.domain.model.MacroDiagnostics
import com.aitavern.world.domain.model.MacroProblem

data class CompatibilityInspection(val warnings: List<String>, val macros: List<MacroProblem>)

/** Static support receipt, never a promise of real-host compatibility. */
object CompatibilityReport {
    private fun inspectionSession() = PresetMacroSession("", preserveMissing = true,
        environment = MacroEnvironment.supportedNames.associateWith { "" })

    private fun inspect(session: PresetMacroSession, text: String, source: String, id: String, field: String = "content"): List<MacroProblem> =
        buildList { session.render(text, source, id, field) { if (size < MacroDiagnostics.MAX_PROBLEMS) add(it) } }

    private fun isVariable(problem: MacroProblem) = problem.reason == "VARIABLE_UNAVAILABLE"
    fun preset(text: String, promptOrder: String? = null): List<String> = inspectPreset(text, promptOrder).warnings
    fun worldbook(text: String): List<String> = inspectWorldbook(text).warnings

    fun inspectPreset(text: String, promptOrder: String? = null): CompatibilityInspection {
        val obj = Json.parseToJsonElement(text) as JsonObject
        val warnings = mutableListOf<String>()
        if (obj["prompts"] !is JsonArray) warnings += "非 Chat Completion 预设：保留资料；context/instruct 执行尚未兼容"
        if (obj["extensions"] is JsonObject) warnings += "扩展设置完整保存；浏览器扩展尚不能在安卓执行"
        val prompts = (obj["prompts"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val groups = (obj["prompt_order"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val selected = groups.firstOrNull { (it["character_id"] as? JsonPrimitive)?.intOrNull == 100001 } ?: groups.firstOrNull()
        val order = promptOrder?.let { Json.parseToJsonElement(it) as? JsonArray } ?: selected?.get("order") as? JsonArray
        val byId = prompts.associateBy { (it["identifier"] as? JsonPrimitive)?.contentOrNull }
        val active = order?.filterIsInstance<JsonObject>()?.filter { (it["enabled"] as? JsonPrimitive)?.booleanOrNull != false }
            ?.mapNotNull { byId[(it["identifier"] as? JsonPrimitive)?.contentOrNull] } ?: prompts
        val session = inspectionSession()
        val macros = active.asSequence().flatMapIndexed { index, prompt ->
            inspect(session, (prompt["content"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                "PRESET", (prompt["identifier"] as? JsonPrimitive)?.contentOrNull ?: "prompt-$index").asSequence()
        }.distinct().take(MacroDiagnostics.MAX_PROBLEMS).toList()
        val runtimeVariables = macros.filter(::isVariable)
        if (runtimeVariables.isNotEmpty()) warnings += "含聊天变量：${runtimeVariables.map { "${it.macro}::${it.variable}" }.distinct().take(8).joinToString()}。实际生成时读取当前分支；未赋值时为空"
        val unsupported = macros.filterNot(::isVariable).map { if (it.variable != null) "${it.macro}::${it.variable}" else it.macro }.distinct()
        if (unsupported.isNotEmpty()) warnings += "含尚未执行的宏：${unsupported.take(8).joinToString()}" +
            if (unsupported.size > 8) " 等 ${unsupported.size} 项" else ""
        if (active.any { (it["content"] as? JsonPrimitive)?.contentOrNull.orEmpty().contains("{{setvar::", ignoreCase = true) })
            warnings += "变量随当前聊天分支保存；未赋值变量展开为空文字。酒馆外部历史变量需在星梦内初始化"
        listOf("min_p", "top_a", "assistant_prefill", "custom_include_body", "custom_include_headers").forEach {
            val value = obj[it]
            if (value != null && value != JsonNull && value.toString() !in listOf("0", "0.0", "\"\""))
                warnings += "$it 已保存，当前请求尚未使用"
        }
        return CompatibilityInspection(warnings, macros)
    }

    fun inspectWorldbook(text: String): CompatibilityInspection {
        val root = Json.parseToJsonElement(text) as JsonObject
        val originalEntries = (root["entries"] as? JsonObject).orEmpty()
        val entries = originalEntries.values.filterIsInstance<JsonObject>()
        val warnings = mutableListOf<String>()
        listOf("vectorized", "ignoreBudget", "matchPersonaDescription", "matchCharacterDescription",
            "matchCharacterPersonality", "matchCharacterDepthPrompt", "matchScenario", "matchCreatorNotes").forEach { key ->
            if (entries.any { (it[key] as? JsonPrimitive)?.booleanOrNull == true })
                warnings += "$key 已保存，当前尚未执行；含此规则的条目需停用后才能聊天"
        }
        if (entries.any { (it["characterFilter"] as? JsonObject).orEmpty().values.any { value ->
                value != JsonNull && value != JsonPrimitive(false) && value != JsonArray(emptyList()) } })
            warnings += "人物过滤已保存，尚未执行"
        if (entries.any { (it["content"] as? JsonPrimitive)?.contentOrNull.orEmpty().lineSequence().any { line -> line.startsWith("@@") } })
            warnings += "世界书装饰器已保存，尚未执行"
        if (entries.any { (it["triggers"] as? JsonArray).orEmpty().isNotEmpty() })
            warnings += "生成类型过滤已保存，尚未执行"
        val macros = originalEntries.asSequence().flatMap { (key, value) ->
            val entry = value as? JsonObject ?: return@flatMap emptySequence()
            inspect(inspectionSession(), (entry["content"] as? JsonPrimitive)?.contentOrNull.orEmpty(), "WORLDBOOK", key).asSequence() +
                sequenceOf("key", "keysecondary").flatMap { field -> (entry[field] as? JsonArray).orEmpty().asSequence().flatMap {
                    inspect(inspectionSession(), (it as? JsonPrimitive)?.contentOrNull.orEmpty(), "WORLDBOOK", key, field).asSequence()
                } }
        }.distinct().take(MacroDiagnostics.MAX_PROBLEMS).toList()
        val runtimeVariables = macros.filter(::isVariable)
        if (runtimeVariables.isNotEmpty()) warnings += "含聊天变量：${runtimeVariables.map { "${it.macro}::${it.variable}" }.distinct().joinToString()}。实际生成时读取当前分支；未赋值时为空"
        val unsupportedMacros = macros.filterNot(::isVariable).map { if (it.variable != null) "${it.macro}::${it.variable}" else it.macro }.distinct()
        if (unsupportedMacros.isNotEmpty()) warnings += "含尚未执行的世界书宏：${unsupportedMacros.joinToString()}"
        return CompatibilityInspection(warnings, macros)
    }
}
