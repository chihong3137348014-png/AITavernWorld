package com.aitavern.world.domain.engine.prompt

import com.aitavern.world.domain.model.MacroDiagnostics
import com.aitavern.world.domain.model.MacroProblem
import kotlinx.serialization.json.*
import java.time.ZonedDateTime

/** Per-generation state. The caller commits changes after a completed reply. */
class PresetMacroSession(
    private val lastUserMessage: String,
    private val randomIndex: (Int) -> Int = { kotlin.random.Random.nextInt(it) },
    initialValues: Map<String, String> = emptyMap(),
    private val preserveMissing: Boolean = false,
    private val environment: Map<String, String> = emptyMap(),
    private val branchId: String = "",
    initialGlobals: Map<String, String> = emptyMap(),
    private val now: ZonedDateTime = ZonedDateTime.now(),
    private val greetings: List<String> = emptyList(),
    private val keepBuiltInLiterals: Boolean = false,
    private val messageVariables: JsonObject? = null,
) {
    private val values = initialValues.toMutableMap()
    private val globals = initialGlobals.toMutableMap()
    private val globalWrites = mutableListOf<(MutableMap<String, String>) -> Unit>()
    private val missing = linkedSetOf<String>()
    private val retained = linkedSetOf<MacroProblem>()
    internal var outlets: Map<String, String> = emptyMap()
    val snapshot: Map<String, String> get() = values.toMap()
    val missingVariables: Set<String> get() = missing.toSet()
    internal val compatibilityWarnings: List<MacroProblem> get() = retained.toList()
    val hasGlobalChanges: Boolean get() = globalWrites.isNotEmpty()

    fun applyGlobalChanges(latest: MutableMap<String, String>) {
        globalWrites.forEach { it(latest) }
    }

    fun render(
        text: String,
        source: String = "PRESET",
        sourceId: String = "",
        field: String = "content",
        overrides: Map<String, String> = emptyMap(),
        transform: (String) -> String = { it },
        report: (MacroProblem) -> Unit = {},
    ): String {
        if ("{{" !in text && '\\' !in text && '<' !in text) return text
        val input = LEGACY_NAMES.replace(LEGACY_TIME.replace(text) { "{{time::" + it.groupValues[1] + "}}" }) {
            val name = it.groupValues[1].lowercase()
            "{{" + (if (name == "bot") "char" else name) + "}}"
        }
        return Evaluation(source, sourceId, field, environment + overrides, transform, report).render(input)
    }

    private inner class Evaluation(
        val source: String, val id: String, val field: String, val env: Map<String, String>,
        val transform: (String) -> String, val report: (MacroProblem) -> Unit,
    ) {
        private var depth = 0
        private val expanding = mutableSetOf<String>()
        private val path = ArrayDeque<Int>()

        fun render(text: String): String {
            if (++depth > MAX_DEPTH) {
                issue("unknown", "NESTED_MACRO", 0)
                depth--
                return text
            }
            return try {
                val template = MacroTemplate(text)
                val output = StringBuilder()
                var cursor = 0
                var trimNext = false
                for (tag in template.tags) {
                    if (tag.start < cursor) continue
                    val literal = unescape(text.substring(cursor, tag.start))
                    val beforeTag = if (trimNext) literal.dropWhile(::lineBreak) else literal
                    output.append(beforeTag)
                    if (beforeTag.isNotEmpty()) trimNext = false
                    val end = template.closing[tag.start]
                    cursor = end?.end ?: tag.end
                    if (tag.name == "trim" && !tag.close && tag.argument.isBlank() && end == null) {
                        while (output.lastOrNull() == '\n') {
                            output.setLength(output.length - 1)
                            if (output.lastOrNull() == '\r') output.setLength(output.length - 1)
                        }
                        trimNext = true
                        continue
                    }
                    path.addLast(tag.start)
                    val replacement = try { evaluate(template, tag, end) } finally { path.removeLast() }
                    if (replacement == null) {
                        unresolved(tag)
                        output.append(text, tag.start, cursor)
                        trimNext = false
                    } else {
                        val value = if (depth == 1) transform(replacement) else replacement
                        val visible = if (trimNext && tag.name == "newline") value.dropWhile(::lineBreak) else value
                        output.append(visible)
                        if (visible.isNotEmpty()) trimNext = false
                    }
                }
                val tail = text.substring(cursor)
                output.append(unescape(if (trimNext) tail.dropWhile(::lineBreak) else tail)).toString()
            } finally {
                depth--
            }
        }

        private fun issue(name: String, reason: String, position: Int, variable: String? = null) {
            report(MacroProblem(name.take(40), variable?.take(80), reason, source, id, field, position))
        }

        private fun unresolved(tag: MacroTag) {
            val name = tag.name.takeIf { NAME.matches(it) } ?: "unknown"
            val keepLiteral = keepBuiltInLiterals && field == "content" && when (source) {
                "CHARACTER_PROMPT", "SYSTEM_PROMPT" -> name == "unknown"
                "WORLDBOOK" -> name == "unknown" || name == "format_message_variable"
                else -> false
            }
            if (keepLiteral) {
                if (retained.size < MacroDiagnostics.MAX_PROBLEMS) {
                    retained += MacroProblem(name, reason = MacroDiagnostics.PRESET_LITERAL_PRESERVED,
                        source = source, sourceId = id, field = field, offset = tag.start)
                }
            } else issue(name, "NOT_IMPLEMENTED", tag.start)
        }

        private fun value(name: String): String? {
            if (name == "lastusermessage") return lastUserMessage
            val value = env[name] ?: return null
            if (name !in TEMPLATE_VALUES || !expanding.add(name)) return value
            return try { render(value) } finally { expanding.remove(name) }
        }

        private fun evaluate(template: MacroTemplate, tag: MacroTag, end: MacroTag?): String? {
            if (tag.close) return null
            if (tag.name in setOf("//", "comment")) return ""
            if (tag.name.startsWith('.') || tag.name.startsWith('$')) return shorthand(tag)
            val scoped = end?.let { template.text.substring(tag.end, it.start) }
            if (tag.name == "if") {
                val arguments = tag.arguments()
                if (arguments.size + (if (scoped == null) 0 else 1) != 2) return null
                val condition = arguments[0].trim()
                val invert = condition.startsWith('!')
                val expression = condition.removePrefix("!").trimStart()
                val result = when {
                    expression.startsWith('.') || expression.startsWith('$') -> render("{{" + expression + "}}")
                    else -> value(expression.lowercase()) ?: render(expression)
                }
                val branches = MacroTemplate(scoped ?: arguments[1])
                val elseTag = branches.elseTag()
                val chosen = when {
                    truthy(result) != invert -> branches.text.substring(0, elseTag?.start ?: branches.text.length)
                    elseTag != null -> branches.text.substring(elseTag.end)
                    else -> ""
                }
                val rendered = render(chosen)
                return if (tag.keepWhitespace) rendered else dedent(rendered)
            }
            val args = tag.arguments().map {
                if (tag.name == "random" || tag.keepWhitespace) it else it.trim()
            }.toMutableList()
            if (scoped != null) args += if (tag.keepWhitespace) scoped else dedent(scoped)
            fun argument(index: Int) = render(args[index])
            if (args.isEmpty()) value(tag.name)?.let { return it }
            if (tag.name == "format_message_variable" && args.size == 1 && messageVariables != null && field == "content") {
                val key = argument(0)
                val data = messageVariables[key] ?: key.split('.').fold(messageVariables as JsonElement?) { parent, segment ->
                    when (parent) {
                        is JsonObject -> parent[segment]
                        is JsonArray -> segment.toIntOrNull()?.let(parent::getOrNull)
                        else -> null
                    }
                }
                // JSON is also valid YAML. Keep inserted values literal even if they contain macro syntax.
                return data?.toString().orEmpty()
            }
            val canonical = VARIABLE_ALIASES[tag.name] ?: tag.name
            val variable = VARIABLE.matchEntire(canonical)
            if (variable != null) {
                val operation = variable.groupValues[1]
                val global = variable.groupValues[2].isNotEmpty()
                val count = when (operation) {
                    "set", "add", "getkey" -> 2
                    "setkey" -> 3
                    else -> 1
                }
                if (args.size != count) return null
                val key = argument(0).trim()
                if (key.isEmpty()) return null
                return variable(operation, global, key, args.drop(1).map(::render), tag)
            }
            return when (tag.name) {
                "noop", "else" -> if (args.isEmpty()) "" else null
                "space", "newline" -> if (args.size <= 1) {
                    val count = if (args.isEmpty()) 1 else argument(0).trim().toIntOrNull() ?: return null
                    (if (tag.name == "space") " " else "\n").repeat(count.coerceIn(0, 10_000))
                } else null
                "trim" -> if (scoped != null && args.size == 1) {
                    val content = render(scoped)
                    if (tag.keepWhitespace) content else dedent(content)
                } else null
                "reverse" -> if (args.size == 1) argument(0).reversed() else null
                "random", "pick" -> {
                    if (args.isEmpty()) return null
                    val choices = if (args.size == 1 && scoped == null) {
                        val list = MacroTemplate(args.single())
                        val separated = list.split("::")
                        if (separated.size > 1) separated.map(String::trim)
                        else list.split(",").map { it.replace("\\,", ",").trim() }
                    } else args
                    val seed = listOf(branchId, source, id, field, path.toList(), template.text).hashCode()
                    val index = if (tag.name == "random") randomIndex(choices.size) else Math.floorMod(seed, choices.size)
                    choices.map(::render)[index]
                }
                "roll" -> if (args.size == 1) roll(argument(0)).orEmpty() else null
                "outlet" -> if (args.size == 1) outlets[argument(0).trim()].orEmpty() else null
                "banned" -> if (args.size == 1) { argument(0); "" } else null
                "charfirstmessage", "greeting" -> if (args.size <= 1) {
                    val index = if (args.isEmpty()) 0 else argument(0).trim().toIntOrNull() ?: return null
                    val greeting = greetings.getOrNull(index).orEmpty()
                    if (!expanding.add("greeting")) greeting else try { render(greeting) } finally { expanding.remove("greeting") }
                } else null
                "hasextension" -> if (args.size == 1) "false" else null
                "time", "date", "weekday", "isotime", "isodate", "datetimeformat", "timediff" ->
                    MacroTime.format(tag.name, args.map(::render), now)
                else -> null
            }
        }

        private fun variable(operation: String, global: Boolean, key: String, args: List<String>, tag: MacroTag): String {
            val scope = if (global) globals else values
            val current = scope[key]
            return when (operation) {
                "get" -> current ?: run {
                    val name = if (global) "getglobalvar" else "getvar"
                    if (preserveMissing) issue(name, "VARIABLE_UNAVAILABLE", tag.start, key)
                    else if (missing.size < MacroDiagnostics.MAX_PROBLEMS) missing += key
                    if (preserveMissing) tag.raw else ""
                }
                "has" -> (key in scope).toString()
                "getkey" -> jsonKey(current, args[0]).let {
                    (it as? JsonPrimitive)?.contentOrNull ?: it?.takeUnless { value -> value == JsonNull }?.toString().orEmpty()
                }
                else -> {
                    update(global, key) { previous ->
                        when (operation) {
                            "set" -> args[0]
                            "add" -> add(previous, args[0])
                            "inc" -> add(previous, "1", JsonPrimitive(1))
                            "dec" -> add(previous, "-1", JsonPrimitive(-1))
                            "setkey" -> setJsonKey(previous, args[0], args[1])
                            else -> null
                        }
                    }
                    if (operation == "inc" || operation == "dec") scope[key].orEmpty() else ""
                }
            }
        }

        private fun shorthand(tag: MacroTag): String? {
            val match = SHORTHAND.matchEntire(tag.body) ?: return null
            val (prefix, key, operator, raw) = match.destructured
            val global = prefix == "$"
            val scope = if (global) globals else values
            val previous = scope[key]
            fun right() = render(raw.trim())
            fun store(value: String) { update(global, key) { value } }
            return when (operator) {
                "" -> if (raw.isBlank()) variable("get", global, key, emptyList(), tag) else null
                "++", "--" -> if (raw.isBlank()) variable(if (operator == "++") "inc" else "dec", global, key, emptyList(), tag) else null
                "=" -> right().let { store(it); "" }
                "+=" -> variable("add", global, key, listOf(right()), tag)
                "-=" -> {
                    val number = right().trim().toDoubleOrNull() ?: return ""
                    update(global, key) { addNumber(it, -number) }
                    ""
                }
                "||" -> if (truthy(previous)) previous.orEmpty() else right()
                "??" -> previous ?: right()
                "||=", "??=" -> {
                    fun keep(value: String?) = if (operator == "||=") truthy(value) else value != null
                    if (keep(previous)) previous.orEmpty() else right().also { value ->
                        update(global, key) { latest -> if (keep(latest)) latest else value }
                    }
                }
                "==" -> (previous.orEmpty() == right()).toString()
                "!=" -> (previous.orEmpty() != right()).toString()
                else -> {
                    val left = number(previous)
                    val right = number(right())
                    when (operator) {
                        ">" -> left > right
                        "<" -> left < right
                        ">=" -> left >= right
                        else -> left <= right
                    }.toString()
                }
            }
        }
    }

    private fun update(global: Boolean, key: String, operation: (String?) -> String?) {
        val write: (MutableMap<String, String>) -> Unit = { scope ->
            val result = operation(scope[key])
            if (result == null) scope.remove(key) else scope[key] = result
        }
        write(if (global) globals else values)
        if (global) globalWrites += write
    }

    private fun roll(expression: String): String? {
        val input = expression.trim()
        val match = DICE.matchEntire(if (input.isNotEmpty() && input.all(Char::isDigit)) "1d" + input else input) ?: return null
        val count = match.groupValues[1].ifBlank { "1" }.toIntOrNull() ?: return null
        val sides = match.groupValues[2].toIntOrNull() ?: return null
        val adjustment = match.groupValues[3].replace(" ", "").ifBlank { "0" }.toLongOrNull() ?: return null
        if (count !in 1..10_000 || sides < 1) return null
        var total = adjustment
        repeat(count) { total += randomIndex(sides).toLong() + 1 }
        return total.toString()
    }

    companion object {
        private const val MAX_DEPTH = 48
        private val NAME = Regex("[a-z][a-z0-9_-]*")
        private val LEGACY_TIME = Regex("""\{\{time_(UTC[+-]\d+)\}\}""", RegexOption.IGNORE_CASE)
        private val LEGACY_NAMES = Regex("<(user|bot|char|group|charifnotgroup)>", RegexOption.IGNORE_CASE)
        private val SHORTHAND = Regex("""([.$])([\p{L}](?:[\p{L}\d_-]*[\p{L}\d])?)\s*(\|\|=|\?\?=|\+\+|--|\+=|-=|==|!=|>=|<=|\|\||\?\?|=|>|<)?([\s\S]*)""")
        private val DICE = Regex("""(\d*)d(\d+)(\s*[+-]\s*\d+)?""", RegexOption.IGNORE_CASE)
        private val VARIABLE = Regex("(get|set|add|inc|dec|has|delete|getkey|setkey)(global)?var")
        private val VARIABLE_ALIASES = mapOf(
            "varexists" to "hasvar", "flushvar" to "deletevar",
            "globalvarexists" to "hasglobalvar", "flushglobalvar" to "deleteglobalvar",
            "getvarkey" to "getkeyvar", "getvarindex" to "getkeyvar",
            "setvarkey" to "setkeyvar", "setvarindex" to "setkeyvar",
            "getglobalvarkey" to "getkeyglobalvar", "getglobalvarindex" to "getkeyglobalvar",
            "setglobalvarkey" to "setkeyglobalvar", "setglobalvarindex" to "setkeyglobalvar",
        )
        private val TEMPLATE_VALUES = setOf(
            "description", "chardescription", "personality", "charpersonality", "scenario", "charscenario",
            "mesexamples", "mesexamplesraw", "persona", "charprompt", "charinstruction", "chardepthprompt",
            "charcreatornotes", "creatornotes", "systemprompt", "defaultsystemprompt", "authorsnote", "charauthorsnote",
            "defaultauthorsnote", "original",
        )
        private fun truthy(value: String?) = value.orEmpty().trim().lowercase() !in setOf("", "false", "0", "off", "no")
        private fun number(value: String?) = value.orEmpty().trim().ifEmpty { "0" }.toDoubleOrNull() ?: Double.NaN
        private fun decimal(value: Double) = if (value.isFinite()) java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else value.toString()
        private fun addNumber(previous: String?, delta: Double): String = decimal((number(previous).takeUnless { it.isNaN() } ?: 0.0) + delta)
        private fun add(previous: String?, value: String, item: JsonPrimitive = JsonPrimitive(value)): String {
            val list = parseJson(previous) as? JsonArray
            if (list != null) return JsonArray(list + item).toString()
            val left = number(previous)
            val right = number(value)
            return if (!left.isNaN() && !right.isNaN()) decimal(left + right) else previous.orEmpty() + value
        }
        private fun jsonKey(previous: String?, key: String): JsonElement? =
            when (val json = parseJson(previous)) {
                is JsonObject -> json[key]
                is JsonArray -> key.toIntOrNull()?.let { json.getOrNull(it) }
                else -> null
            }
        private fun setJsonKey(previous: String?, key: String, value: String): String? {
            val json = parseJson(previous)
            val item = parseJson(value) ?: JsonPrimitive(value)
            if (json is JsonObject) return JsonObject(json + (key to item)).toString()
            val index = key.toIntOrNull()
            if (index == null) return JsonObject(mapOf(key to item)).toString()
            if (index !in 0..10_000) return previous
            val items = (json as? JsonArray).orEmpty()
            return JsonArray(List(maxOf(items.size, index + 1)) { if (it == index) item else items.getOrNull(it) ?: JsonNull }).toString()
        }
        private fun parseJson(value: String?): JsonElement? = value?.let {
            runCatching { Json.parseToJsonElement(it) }.getOrNull()?.takeUnless { element ->
                element is JsonPrimitive && element != JsonNull && !element.isString &&
                    element.booleanOrNull == null && element.doubleOrNull?.isFinite() != true
            }
        }
        private fun lineBreak(c: Char) = c == '\r' || c == '\n'
        private fun unescape(text: String) = text.replace("\\{", "{").replace("\\}", "}").replace("\\|", "|")
        private fun dedent(text: String): String {
            val lines = text.lines().dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
            val indent = lines.firstOrNull()?.takeWhile { it == ' ' || it == '\t' }.orEmpty()
            return lines.joinToString("\n") { it.removePrefix(indent) }.trim()
        }
    }
}
