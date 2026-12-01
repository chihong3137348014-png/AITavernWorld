package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

/** Diagnostic metadata only: never stores prompt text, variable values or random candidates. */
@Serializable
data class MacroProblem(val macro: String, val variable: String? = null, val reason: String,
    val source: String, val sourceId: String, val field: String = "content",
    val offset: Int? = null, val syntax: String? = null)

class MacroCompatibilityException(problems: List<MacroProblem>) : IllegalArgumentException(
    "宏尚未支持或缺少变量，已停止生成。请到设置→错误日志查看来源（最多列出100项）。"
) {
    val problems: List<MacroProblem> = problems.take(MacroDiagnostics.MAX_PROBLEMS)
}

object MacroDiagnostics {
    const val MAX_PROBLEMS = 100
    const val PRESET_LITERAL_PRESERVED = "PRESET_LITERAL_PRESERVED"
    private val pattern = Regex("\\{\\{([^{}]+)\\}\\}")
    private val namePattern = Regex("[a-z][a-z0-9_]*")

    fun find(text: String, source: String, sourceId: String, field: String = "content",
        ignored: Set<String> = emptySet()): List<MacroProblem> {
        val ignoredNames = ignored.map { it.lowercase() }.toSet()
        return pattern.findAll(text).mapNotNull { match ->
            val body = match.groupValues[1]
            if (body.lowercase() in ignoredNames) return@mapNotNull null
            val candidate = body.substringBefore("::").trim().lowercase()
            val macro = candidate.takeIf { namePattern.matches(it) }?.take(40) ?: "unknown"
            MacroProblem(macro = macro, variable = if (macro == "getvar") body.substringAfter("::", "").trim().take(80) else null,
                reason = if (macro == "getvar") "VARIABLE_UNAVAILABLE" else "NOT_IMPLEMENTED",
                source = source, sourceId = sourceId, field = field, offset = match.range.first,
                syntax = if (macro == "unknown") when {
                    body.contains("{{") -> "NESTED"
                    body.contains("::") -> "INVALID_NAME_WITH_ARGUMENTS"
                    body.contains(':') -> "SINGLE_COLON"
                    else -> "INVALID_NAME"
                } else null)
        }.distinct().take(MAX_PROBLEMS).toList()
    }
}
