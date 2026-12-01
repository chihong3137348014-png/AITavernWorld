package com.aitavern.world.domain.engine.regex

import com.aitavern.world.domain.model.StRegexScript
import com.aitavern.world.domain.engine.prompt.PresetMacroSession
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * SillyTavern compatible regex engine.
 *
 * Behaviour is mirrored from
 * D:/SillyTavern/public/scripts/extensions/regex/engine.js (ST 1.18.0):
 *
 *   disabled -> markdownOnly/promptOnly -> runOnEdit -> minDepth/maxDepth
 *   -> placement -> substituteRegex -> find -> $1 / $<name> -> trimStrings
 *
 * Only the find pattern is compiled by java.util.regex. The replacement text
 * is inserted literally; no imported script body is ever evaluated.
 */
object StRegexEngine {

    /** Where a string is being processed. Mirrors ST regex_placement. */
    enum class Placement { USER_INPUT, AI_OUTPUT, WORLD_INFO }

    /** Context for one replacement pass. */
    data class Context(
        val placement: Placement,
        val isMarkdown: Boolean = false,
        val isPrompt: Boolean = false,
        val isEdit: Boolean = false,
        val depth: Int? = null,
        /** Macro substitution applied to the replacement text, as ST does. */
        val substitute: (String) -> String = { it },
        val macros: PresetMacroSession? = null,
    )

    data class Result(
        val text: String,
        val applied: Int,
        val skipped: Int,
        val failures: List<String> = emptyList()
    ) {
        val changed: Boolean get() = applied > 0
    }

    /**
     * Parses a find pattern written in ST's "/pattern/flags" form or as a bare
     * pattern. Returns null when the pattern cannot be compiled.
     */
    fun compile(findRegex: String): Compiled? {
        if (findRegex.isEmpty()) return null
        val (pattern, flags) = splitPattern(findRegex)
        return try {
            Compiled(Pattern.compile(pattern, flags), findRegex,
                pattern != findRegex && 'g' in findRegex.substringAfterLast('/'))
        } catch (e: PatternSyntaxException) {
            null
        }
    }

    data class Compiled(val pattern: Pattern, val source: String, val global: Boolean = false)

    /**
     * Splits ST's "/pattern/flags" notation. A pattern that does not start with
     * "/" is used as-is; the trailing slash form is only recognised when a
     * closing slash precedes a valid flag run.
     */
    fun splitPattern(findRegex: String): Pair<String, Int> {
        if (findRegex.length < 2 || !findRegex.startsWith("/")) return findRegex to 0
        val closing = findRegex.lastIndexOf('/')
        if (closing <= 0) return findRegex to 0
        val flagText = findRegex.substring(closing + 1)
        // Only treat the tail as flags when it is a short run of known flags.
        if (flagText.length > 8 || flagText.toSet().size != flagText.length || !flagText.all { it in "gimsu" }) {
            return findRegex to 0
        }
        var flags = 0
        if ('i' in flagText) flags = flags or Pattern.CASE_INSENSITIVE
        if ('s' in flagText) flags = flags or Pattern.DOTALL
        if ('m' in flagText) flags = flags or Pattern.MULTILINE
        return findRegex.substring(1, closing) to flags
    }

    /** True when the rule should run for this context, following ST's order. */
    fun applies(script: StRegexScript, ctx: Context): Boolean {
        if (script.disabled) return false
        if (script.findRegex.isEmpty()) return false
        // ST: (markdownOnly && isMarkdown) || (promptOnly && isPrompt) ||
        //     (!markdownOnly && !promptOnly && !isMarkdown && !isPrompt)
        val modeMatches = (script.markdownOnly && ctx.isMarkdown) ||
            (script.promptOnly && ctx.isPrompt) ||
            (!script.markdownOnly && !script.promptOnly && !ctx.isMarkdown && !ctx.isPrompt)
        if (!modeMatches) return false
        if (ctx.isEdit && !script.runOnEdit) return false
        val depth = ctx.depth
        if (depth != null) {
            val min = script.minDepth
            val max = script.maxDepth
            if (min != null && min >= -1 && depth < min) return false
            if (max != null && max >= 0 && depth > max) return false
        }
        val placementValue = when (ctx.placement) {
            Placement.USER_INPUT -> StRegexScript.USER_INPUT
            Placement.AI_OUTPUT -> StRegexScript.AI_OUTPUT
            Placement.WORLD_INFO -> StRegexScript.WORLD_INFO
        }
        if (!script.placement.contains(placementValue)) return false
        return true
    }

    /**
     * Applies one script after checking whether it applies to this context.
     * This is the safe entry point: placement, depth and mode rules are honoured.
     */
    fun applyOne(script: StRegexScript, raw: String, ctx: Context): String {
        if (!applies(script, ctx)) return raw
        val compiled = compileFind(script, ctx) ?: return raw
        return runScript(script, compiled, raw, ctx)
    }

    /**
     * Runs one script over the text without checking applicability.
     *
     * Mirrors ST's runRegexScript, which assumes the caller already filtered
     * the script list. Prefer [applyOne] or [apply].
     */
    fun run(script: StRegexScript, raw: String, ctx: Context): String {
        val compiled = compileFind(script, ctx) ?: return raw
        return runScript(script, compiled, raw, ctx)
    }

    private fun compileFind(script: StRegexScript, ctx: Context): Compiled? {
        val macros = ctx.macros
        val find = if (macros == null || script.substituteRegex == 0) script.findRegex else
            macros.render(script.findRegex, "REGEX", script.id, "findRegex",
                transform = { if (script.substituteRegex == 2) Pattern.quote(it) else it })
        return compile(find)
    }

    private fun runScript(script: StRegexScript, compiled: Compiled, raw: String, ctx: Context): String {
        val matcher = compiled.pattern.matcher(raw)
        if (!matcher.find()) return raw
        val result = StringBuilder()
        var last = 0
        do {
            result.append(raw, last, matcher.start())
            result.append(replace(script, matcher, ctx))
            last = matcher.end()
        } while (compiled.global && matcher.find())
        result.append(raw, last, raw.length)
        return result.toString()
    }

    /** Applies every applicable script in order. */
    fun apply(scripts: List<StRegexScript>, raw: String, ctx: Context): Result {
        var text = raw
        var applied = 0
        var skipped = 0
        val failures = mutableListOf<String>()
        for (script in scripts) {
            if (!applies(script, ctx)) { skipped++; continue }
            val compiled = compileFind(script, ctx)
            if (compiled == null) {
                failures += script.scriptName.ifBlank { script.id }
                continue
            }
            val before = text
            text = runScript(script, compiled, text, ctx)
            if (text != before) applied++ else skipped++
        }
        return Result(text, applied, skipped, failures)
    }

    /**
     * Builds the replacement for one match.
     * Supports ST numbered/named groups and {{match}}, plus the legacy ${1} form.
     *
     * ST applies trimStrings to every captured value before it is inserted,
     * so a trimmed capture group and a trimmed whole match behave the same.
     */
    private fun replace(script: StRegexScript, matcher: Matcher, ctx: Context): String {
        // Expand placeholders once so captured dollar signs remain literal.
        val template = script.replaceString.replace(Regex("\\{\\{match\\}\\}", RegexOption.IGNORE_CASE)) { "\$0" }
        val references = Regex("\\$\\{(\\d+)\\}|\\$(\\d+)|\\$<([^>]+)>")
        val macros = ctx.macros
        val trims = if (macros == null) script.trimStrings else script.trimStrings.map {
            macros.render(it, "REGEX", script.id, "trimStrings")
        }
        val captures = mutableMapOf<String, String>()
        var prefix = "regexcapture"
        while (template.contains(prefix, ignoreCase = true)) prefix += "x"
        val expanded = references.replace(template) { match ->
            val named = match.groupValues[3]
            val value = if (named.isNotEmpty()) {
                try { matcher.group(named) } catch (_: IllegalArgumentException) { null }
            } else {
                val index = match.groupValues[1].ifBlank { match.groupValues[2] }.toIntOrNull()
                if (index != null && index <= matcher.groupCount()) matcher.group(index) else null
            }
            val trimmed = trimStrings(value.orEmpty(), trims)
            if (macros == null) trimmed else {
                val key = prefix + captures.size
                captures[key] = trimmed
                "{{" + key + "}}"
            }
        }
        return if (macros == null) ctx.substitute(expanded)
            else macros.render(expanded, "REGEX", script.id, "replaceString", overrides = captures)
    }

    /** ST filterString: removes each trim string from the matched text. */
    private fun trimStrings(value: String, trims: List<String>): String {
        if (trims.isEmpty()) return value
        var out = value
        for (t in trims) if (t.isNotEmpty()) out = out.replace(t, "")
        return out
    }
}
