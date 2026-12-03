package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class DiagnosticEvent(
    val id: String = UUID.randomUUID().toString(), val time: Long = System.currentTimeMillis(),
    val severity: String = "ERROR", val stage: String, val code: String, val summary: String,
    val role: String? = null, val worldRef: String? = null, val branchRef: String? = null,
    val macros: List<MacroProblem> = emptyList(), val exceptionType: String? = null,
    val frames: List<String> = emptyList(), val fingerprint: String? = null,
    val appVersion: String = "", val build: String = "20261101-unified-fix-1", val androidApi: Int = 0,
    val promptBudget: PromptBudgetReport? = null,
) {
    fun sanitized() = copy(id = safe(id, 48), severity = if (severity == "WARNING") "WARNING" else "ERROR",
        stage = safe(stage, 40), code = safe(code, 64), summary = safe(summary, 160),
        role = role?.takeIf { it in listOf("Ason", "X") }, worldRef = worldRef?.let { safe(it, 20) },
        branchRef = branchRef?.let { safe(it, 20) }, exceptionType = exceptionType?.let { safe(it, 100) },
        frames = frames.filter { it.startsWith("com.aitavern.world.") }.take(8).map { safe(it, 180) },
        macros = macros.take(100).map { it.copy(macro = safe(it.macro, 40), variable = it.variable?.let { value -> safe(value, 80) },
            reason = safe(it.reason, 40), source = safe(it.source, 40), sourceId = safe(it.sourceId, 80), field = safe(it.field, 40),
            offset = it.offset?.coerceAtLeast(0), syntax = it.syntax?.takeIf { value -> value in setOf("NESTED", "INVALID_NAME_WITH_ARGUMENTS", "SINGLE_COLON", "INVALID_NAME") }) },
        fingerprint = fingerprint?.let { safe(it, 80) }, appVersion = safe(appVersion, 30), build = safe(build, 40))

    companion object {
        fun safe(value: String, limit: Int): String = value
            .replace(Regex("(?i)\\bsk-[a-z0-9_-]+"), "[密钥已隐藏]")
            .replace(Regex("(?i)bearer\\s+[^\\s,;]+"), "Bearer [已隐藏]")
            .replace(Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE), "[地址已隐藏]")
            .replace(Regex("(?i)([\"']?(?:api[_-]?key|authorization|token|password)[\"']?\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;}]+)"), "$1[已隐藏]")
            .replace(Regex("[\\p{Cntrl}&&[^\\n\\t]]"), "").take(limit)
    }
}
