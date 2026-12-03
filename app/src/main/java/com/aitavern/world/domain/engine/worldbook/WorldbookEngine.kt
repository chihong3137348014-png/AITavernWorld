package com.aitavern.world.domain.engine.worldbook

import com.aitavern.world.data.dao.WorldbookActivationDao
import com.aitavern.world.data.dao.WorldbookEntryDao
import com.aitavern.world.data.entity.ActivationCondition
import com.aitavern.world.data.entity.WorldbookActivationEntity
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.domain.model.ChatMessage
import com.aitavern.world.domain.model.WorldbookMatch
import com.aitavern.world.domain.engine.prompt.PresetMacroSession
import com.aitavern.world.domain.model.MacroProblem
import com.aitavern.world.domain.model.MacroCompatibilityException
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WORLDBOOK ENGINE — the dynamic activation system for worldbook entries.
 *
 * Native subset of ST 1.18.0 public/scripts/world-info.js:
 * timing gates, depth-bounded keys, selective logic, inclusion groups,
 * probability, whole-entry estimated budgets, and finite recursive scans.
 * Native condition trees override key matching. Imported unknown fields remain data.
 *
 * The engine is stateless and holds no per-world cache, so it is safe to call
 * concurrently from any coroutine.
 */
@Singleton
class WorldbookEngine @Inject constructor(
    private val worldbookEntryDao: WorldbookEntryDao,
    private val worldbookActivationDao: WorldbookActivationDao,
    private val templates: WorldbookTemplates? = null,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Resolves which worldbook entries are active for the current turn.
     *
     * @param worldId        World whose entries should be evaluated.
     * @param recentMessages Conversation history. Order is normalised internally,
     *                       so both oldest-first and newest-first inputs work.
     * @param currentMessage The incoming user message, which consumes one scan-depth slot unless already in history.
     * @param variables      Runtime world variables. Their names and values join
     *                       the scan corpus so entries can key off live world
     *                       state (e.g. a `location` variable of "Whispering
     *                       Cave" activating an entry keyed on "cave").
     * @param tokenBudget    Global ceiling on total tokens for the returned set.
     * @return Activated entries, highest priority first, within budget.
     */
    suspend fun getActiveEntries(
        worldId: String,
        recentMessages: List<ChatMessage>,
        currentMessage: String,
        variables: Map<String, Any> = emptyMap(),
        tokenBudget: Int = DEFAULT_TOKEN_BUDGET,
        session: WorldbookScanSession? = null,
        additionalEntries: List<WorldbookEntryEntity> = emptyList(),
    ): List<WorldbookMatch> {
        val collected = com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter.visibleEntries(
            worldbookEntryDao.getEnabledByWorld(worldId), session?.editableCardBooks.orEmpty(),
        ) + additionalEntries.filter { it.isEnabled }
        require(collected.all { it.worldId == worldId } && collected.map { it.id }.distinct().size == collected.size) {
            "世界书条目归属错误或 ID 重复，未执行扫描"
        }
        val sourceEntries = collected.distinctBy(com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter::sortedSourceKey).sortedByDescending { it.priority }
        val rawById = sourceEntries.associate { it.id to original(it) }
        fun raw(entry: WorldbookEntryEntity) = rawById.getValue(entry.id)
        fun recursive(entry: WorldbookEntryEntity): Boolean = settings(entry).flag("recursive_scanning")
        val recursionEnabled = sourceEntries.any(::recursive)
        for (entry in sourceEntries) {
            val raw = raw(entry)
            val timed = listOf("sticky", "cooldown", "delay").any { raw.number(it) > 0 }
            require(!timed || session != null) { "世界书条目「${entry.name}」需要聊天分支计时上下文；尚未移植到无上下文的调用。" }
            require(!raw.flag("vectorized") &&
                !raw.flag("ignoreBudget") && (raw["triggers"] as? JsonArray).orEmpty().isEmpty() &&
                (raw["characterFilter"] as? JsonObject).orEmpty().values.all {
                    it == JsonNull || it == JsonPrimitive(false) || it == JsonArray(emptyList())
                } && listOf("matchPersonaDescription", "matchCharacterDescription", "matchCharacterPersonality",
                    "matchCharacterDepthPrompt", "matchScenario", "matchCreatorNotes").none { raw.flag(it) } &&
                !entry.content.lineSequence().any { it.startsWith("@@") }) {
                "世界书条目「${entry.name}」含尚未移植的向量、预算豁免、生成类型、人物过滤、附加扫描或装饰器规则。资料已保存；请停用该条目后重试。"
            }
        }
        session?.prepare(sourceEntries, ::raw)
        val macros = session?.macros ?: PresetMacroSession(
            recentMessages.lastOrNull { it.role == com.aitavern.world.domain.model.MessageRole.USER }?.content ?: currentMessage,
            initialValues = session?.localMacroVariables.orEmpty(), environment = session?.macroValues.orEmpty())
        fun substitute(text: String, entry: WorldbookEntryEntity, field: String): String {
            val owner = (metadata(entry)["st_card_owner_id"] as? JsonPrimitive)?.contentOrNull
            val problems = mutableListOf<MacroProblem>()
            val rendered = macros.render(text, "WORLDBOOK", entry.id, field,
                overrides = session?.ownerMacroValues?.get(owner).orEmpty()) {
                if (problems.size < 100) problems += it
            }
            if (problems.isNotEmpty()) throw MacroCompatibilityException(problems)
            return rendered
        }
        val enabledEntries = sourceEntries.map { entry -> entry.copy(
            keys = JsonArray(parseKeys(entry.keys).map { JsonPrimitive(substitute(it, entry, "key")) }).toString(),
            secondaryKeys = entry.secondaryKeys?.let { JsonArray(parseKeys(it).map { key -> JsonPrimitive(substitute(key, entry, "keysecondary")) }).toString() },
        ) }
        val rules = worldbookActivationDao.getByWorld(worldId).groupBy { it.entryId }
        val random = session?.random ?: kotlin.random.Random.Default
        val selected = linkedMapOf<String, WorldbookEntryEntity>()
        val skipped = mutableSetOf<String>()
        var recursionText = ""
        var recursion = false
        var overflow = false
        var used = 0
        val levels = enabledEntries.map { raw(it).recursionLevel() }.filter { it > 0 }.distinct().sorted().toMutableList()
        var delayLevel = if (levels.isEmpty()) 0 else levels.removeAt(0)
        // Each pass either accepts a new entry or advances a finite delayed-recursion level.
        repeat(enabledEntries.size + levels.size + 2) {
            val scanById = enabledEntries.associate { entry ->
                entry.id to buildScanText(recentMessages,
                    if (session?.currentAlreadyInHistory == true) "" else currentMessage,
                    entry.scanDepth, renderVariables(variables)).let { text ->
                    if (entry.scanDepth > 0 && recursion) text + "\n\u0001" + recursionText else text
                }
            }
            val candidates = enabledEntries.filter { entry ->
                val raw = raw(entry)
                val sticky = session?.isSticky(entry) == true
                    entry.id !in selected && entry.id !in skipped &&
                    (session == null || session.messageCount >= raw.number("delay")) &&
                    (sticky || session?.isCooling(entry) != true) &&
                    (sticky || raw.recursionLevel() == 0 || recursion && raw.recursionLevel() <= delayLevel) &&
                    (sticky || !recursion || !recursionEnabled || !raw.flag("excludeRecursion")) &&
                    (sticky || entry.isConstant || if (rules[entry.id].orEmpty().isNotEmpty())
                        evaluateConditionRules(rules.getValue(entry.id), scanById.getValue(entry.id))
                    else evaluateKeywords(entry, scanById.getValue(entry.id)))
            }.sortedByDescending { session?.isSticky(it) == true }.toMutableList()
            filterGroups(candidates, selected.values.toList(), scanById, session, random)
            val accepted = mutableListOf<WorldbookEntryEntity>()
            for (entry in candidates) {
                val raw = raw(entry)
                if (raw.flag("useProbability") && session?.isSticky(entry) != true &&
                    raw.number("probability", 100) < 100 && random.nextDouble() * 100 > raw.number("probability", 100)) {
                    skipped += entry.id
                    continue
                }
                val body = if (WorldbookTemplates.supports(entry)) {
                    val result = templates?.render(entry, session?.templateVariables)?.text
                    if (result.isNullOrBlank()) {
                        skipped += entry.id
                        continue
                    }
                    result
                } else entry.content
                val rendered = entry.copy(content = substitute(body, entry, "content"))
                val cost = estimateTokens(rendered.content)
                if (cost >= tokenBudget - used || entry.tokenBudget?.let { it > 0 && cost > it } == true) {
                    overflow = true
                    skipped += entry.id
                    session?.recordBudgetOmission(com.aitavern.world.domain.engine.prompt.approximatePromptTokens(rendered.content))
                    continue
                }
                selected[entry.id] = rendered
                accepted += rendered
                used += cost
            }
            val recursiveEntries = accepted.filter { !raw(it).flag("preventRecursion") }
            if (!overflow && recursiveEntries.isNotEmpty()) {
                recursionText += recursiveEntries.joinToString("\n", prefix = "\n") { it.content }
            }
            if (!overflow && recursionEnabled && recursiveEntries.isNotEmpty()) {
                recursion = true
            } else if (!overflow && levels.isNotEmpty()) {
                delayLevel = levels.removeAt(0)
                recursion = true
            } else {
                session?.activate(sourceEntries.filter { it.id in selected }, ::raw)
                return selected.values.sortedByDescending { it.priority }.map { entry ->
                    entry.toMatch(entry.content, estimateTokens(entry.content)).copy(
                        macrosExpanded = true, outletName = (raw(entry)["outletName"] as? JsonPrimitive)?.contentOrNull)
                }
            }
        }
        error("世界书递归扫描未能结束；未提交计时记录")
    }

    private fun metadata(entry: WorldbookEntryEntity): JsonObject = entry.metadata?.let {
        runCatching { json.parseToJsonElement(it) as JsonObject }.getOrNull()
    } ?: buildJsonObject {}
    private fun original(entry: WorldbookEntryEntity) = metadata(entry)["st_original_entry"] as? JsonObject ?: buildJsonObject {}
    private fun settings(entry: WorldbookEntryEntity) = metadata(entry)["st_book_settings"] as? JsonObject ?: buildJsonObject {}
    private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true
    private fun JsonObject.number(key: String, default: Int = 0) = (get(key) as? JsonPrimitive)?.intOrNull ?: default
    private fun JsonObject.recursionLevel(): Int = if (flag("delayUntilRecursion")) 1 else number("delayUntilRecursion").coerceAtLeast(0)
    private fun groups(entry: WorldbookEntryEntity) = ((original(entry)["group"] as? JsonPrimitive)?.contentOrNull ?: "")
        .split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun filterGroups(
        candidates: MutableList<WorldbookEntryEntity>, selected: List<WorldbookEntryEntity>,
        scanById: Map<String, String>, session: WorldbookScanSession?, random: kotlin.random.Random,
    ) {
        for (group in candidates.flatMap(::groups).distinct()) {
            val members = candidates.filter { group in groups(it) }
            val sticky = members.filter { session?.isSticky(it) == true }
            if (sticky.isNotEmpty()) { candidates.removeAll(members - sticky.toSet()); continue }
            if (selected.any { group in groups(it) }) { candidates.removeAll(members.toSet()); continue }
            if (members.size <= 1) continue
            val scores = members.associateWith { score(it, scanById.getValue(it.id)) }
            val max = scores.values.maxOrNull() ?: 0
            candidates.removeAll(members.filter { original(it).flag("useGroupScoring") && scores.getValue(it) < max }.toSet())
            val survivors = members.filter { it in candidates }
            if (survivors.isEmpty()) continue
            val overrides = survivors.filter { original(it).flag("groupOverride") }
            val winner = if (overrides.isNotEmpty()) overrides.maxBy { it.priority } else {
                val weights = survivors.map {
                    ((original(it)["groupWeight"] as? JsonPrimitive)?.doubleOrNull ?: 100.0).coerceAtLeast(0.0)
                }
                val roll = random.nextDouble() * weights.sum()
                var cumulative = 0.0
                survivors[weights.indexOfFirst { cumulative += it; cumulative >= roll }.coerceAtLeast(0)]
            }
            candidates.removeAll((survivors - winner).toSet())
        }
    }

    private fun score(entry: WorldbookEntryEntity, text: String): Int {
        val primary = parseKeys(entry.keys)
        if (primary.isEmpty()) return 0
        val secondary = entry.secondaryKeys?.let(::parseKeys).orEmpty()
        val hits = primary.count { matchesKeyword(entry, it, text) }
        val extra = secondary.count { matchesKeyword(entry, it, text) }
        return when (original(entry).number("selectiveLogic")) {
            0 -> hits + extra
            3 -> hits + if (extra == secondary.size) extra else 0
            else -> hits
        }
    }

    private fun matchesKeyword(entry: WorldbookEntryEntity, key: String, scanText: String): Boolean {
        val raw = original(entry)
        val caseSensitive = raw.flag("caseSensitive")
        val wholeWords = raw.flag("matchWholeWords")
        if (key.startsWith('/')) return matchesSingleKey(key, scanText)
        if (!wholeWords || key.any { it.isWhitespace() }) return scanText.contains(key, ignoreCase = !caseSensitive)
        val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return Regex("(?:^|[^A-Za-z0-9_])(" + Regex.escape(key) + ")(?:$|[^A-Za-z0-9_])", options).containsMatchIn(scanText)
    }

    // ── Entry evaluation ─────────────────────────────────────────────────────

    /**
     * Primary keys are OR'd: any one match activates. Secondary keys, when
     * present, are an additional AND gate — they sharpen a primary hit rather
     * than standing in for it.
     */
    private fun evaluateKeywords(entry: WorldbookEntryEntity, scanText: String): Boolean {
        val metadata = entry.metadata?.let { runCatching { json.parseToJsonElement(it) as JsonObject }.getOrNull() }
        val original = metadata?.get("st_original_entry") as? JsonObject
        fun matches(key: String) = matchesKeyword(entry, key, scanText)
        val primaryKeys = parseKeys(entry.keys)
        if (primaryKeys.isEmpty()) return false
        if (!primaryKeys.any(::matches)) return false

        val selective = (original?.get("selective") as? JsonPrimitive)?.booleanOrNull
            ?: (metadata?.get("st_selective") as? JsonPrimitive)?.booleanOrNull
        if (selective == false) return true

        val secondaryJson = entry.secondaryKeys
        if (secondaryJson.isNullOrBlank()) return true

        val secondaryKeys = parseKeys(secondaryJson)
        // An unparseable secondary list must not silently block a primary hit.
        if (secondaryKeys.isEmpty()) return true

        val logic = (original?.get("selectiveLogic") as? JsonPrimitive)?.intOrNull
            ?: (metadata?.get("st_selectiveLogic") as? JsonPrimitive)?.intOrNull ?: 0
        return when (logic) {
            0 -> secondaryKeys.any(::matches)
            1 -> !secondaryKeys.all(::matches)
            2 -> !secondaryKeys.any(::matches)
            3 -> secondaryKeys.all(::matches)
            else -> false
        }
    }

    /**
     * A single stored rule matching is enough — multiple activation entities on
     * one entry are alternative strategies, so they are OR'd together.
     * A malformed rule is skipped rather than aborting the whole evaluation.
     */
    private fun evaluateConditionRules(
        rules: List<WorldbookActivationEntity>,
        scanText: String,
    ): Boolean = rules.any { rule ->
        val condition = runCatching {
            json.decodeFromString<ActivationCondition>(rule.condition)
        }.getOrNull()

        condition != null && evaluateCondition(condition, scanText)
    }

    // ── Condition tree ───────────────────────────────────────────────────────

    /**
     * Recursively evaluates a condition tree against the scan corpus.
     * The stored JSON uses a `type` discriminator that matches the
     * `@SerialName` values declared on [ActivationCondition].
     */
    private fun evaluateCondition(condition: ActivationCondition, scanText: String): Boolean =
        when (condition) {
            is ActivationCondition.Keyword ->
                if (condition.caseSensitive) {
                    scanText.contains(condition.value)
                } else {
                    scanText.contains(condition.value, ignoreCase = true)
                }

            is ActivationCondition.And ->
                condition.conditions.all { evaluateCondition(it, scanText) }

            is ActivationCondition.Or ->
                condition.conditions.any { evaluateCondition(it, scanText) }

            is ActivationCondition.Not ->
                !evaluateCondition(condition.condition, scanText)
        }

    // ── Scan corpus ──────────────────────────────────────────────────────────

    /**
     * Assembles the text searched for keyword hits: the incoming message plus
     * the [scanDepth] most recent messages, plus live variable names/values.
     *
     * Callers may hand messages in either chronological direction; the newest
     * end is detected from timestamps, so scan depth always means "most recent".
     */
    private fun buildScanText(
        recentMessages: List<ChatMessage>,
        currentMessage: String,
        scanDepth: Int,
        variableText: String,
    ): String {
        val depth = scanDepth.coerceIn(0, 1000)
        if (depth == 0) return ""
        val newestFirst = if (recentMessages.size >= 2 && recentMessages.first().createdAt > recentMessages.last().createdAt)
            recentMessages else recentMessages.asReversed()
        val incoming = if (currentMessage.isNotEmpty()) listOf(currentMessage.trim()) else emptyList()
        val text = (incoming + newestFirst.map { it.content.trim() }).take(depth).joinToString("\n\u0001")
        return "\u0001" + text + if (variableText.isNotEmpty()) "\n\u0001$variableText" else ""
    }

    /**
     * Flattens runtime variables into scan text so world state participates in
     * activation, e.g. `location` -> "location Whispering Cave".
     */
    private fun renderVariables(variables: Map<String, Any>): String {
        if (variables.isEmpty()) return ""
        return variables.entries.joinToString(separator = " ") { (name, value) ->
            "$name $value"
        }
    }

    // ── Key matching ─────────────────────────────────────────────────────────

    /**
     * One key against the corpus. Two forms are supported:
     *
     *  - Literal: a case-insensitive substring search. Single words match
     *    anywhere, so "sword" fires on "swordsman"; multi-word keys behave as
     *    exact phrases, so "magic sword" does not fire on "magic, a sword".
     *  - Pattern: `/regex/flags` with optional i (ignore case), m (multiline)
     *    and s (dot matches newline). An invalid pattern degrades to a literal
     *    match rather than throwing mid-evaluation.
     */
    private fun matchesSingleKey(key: String, text: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return false

        if (trimmed.length >= 3 && trimmed.startsWith('/')) {
            val closing = trimmed.lastIndexOf('/')
            if (closing > 0) {
                val pattern = trimmed.substring(1, closing)
                val flags = trimmed.substring(closing + 1)

                if (pattern.isNotEmpty()) {
                    val options = buildSet {
                        if ('i' in flags) add(RegexOption.IGNORE_CASE)
                        if ('m' in flags) add(RegexOption.MULTILINE)
                        if ('s' in flags) add(RegexOption.DOT_MATCHES_ALL)
                    }
                    val compiled = runCatching { Regex(pattern, options) }.getOrNull()
                    if (compiled != null) return compiled.containsMatchIn(text)
                }
            }
        }

        return text.contains(trimmed, ignoreCase = true)
    }

    // ── Key parsing ──────────────────────────────────────────────────────────

    /**
     * Parses the JSON stored in the `keys` and `secondary_keys` columns.
     *
     * Accepts a bare array (`["dragon","fire"]`) or the object wrapper the
     * data layer also emits (`{"keys":["dragon","fire"]}`). If the column is
     * not valid JSON at all, it falls back to comma-separated parsing so a
     * hand-written row still activates.
     */
    private fun parseKeys(keysJson: String): List<String> {
        if (keysJson.isBlank()) return emptyList()

        val element = runCatching { json.parseToJsonElement(keysJson.trim()) }.getOrNull()
            ?: return keysJson.split(',')
                .map { it.trim().trim('"') }
                .filter { it.isNotEmpty() }

        val raw = when (element) {
            is JsonArray -> element
            is JsonObject -> (element["keys"] as? JsonArray).orEmpty()
            else -> JsonArray(emptyList())
        }

        return raw.mapNotNull { item ->
            (item as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }

    // ── Token accounting ─────────────────────────────────────────────────────

    /**
     * Approximates the token cost of [text].
     *
     * Uses the larger of characters/4 and whitespace count. This is a native
     * estimate, not the installed Tavern/model tokenizer; CJK costs can differ.
     */
    private fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        val byChars = (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
        val byWords = text.count { it.isWhitespace() } + 1
        return maxOf(byChars, byWords, 1)
    }

    /** Adapts a persisted entry plus its final content into a prompt-ready match. */
    private fun WorldbookEntryEntity.toMatch(content: String, tokenCount: Int): WorldbookMatch =
        WorldbookMatch(
            entryId = id,
            name = name,
            content = content,
            priority = priority,
            insertionPosition = insertionPosition,
            tokenCount = tokenCount,
            depth = metadata?.let { runCatching { (json.parseToJsonElement(it) as JsonObject)["st_original_entry"] as? JsonObject }.getOrNull() }
                ?.get("depth")?.let { (it as? JsonPrimitive)?.intOrNull } ?: 4,
            role = metadata?.let { runCatching { (json.parseToJsonElement(it) as JsonObject)["st_role"] }.getOrNull() }
                ?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0,
        )

    companion object {
        /** Applied when the caller does not specify a global budget. */
        private const val DEFAULT_TOKEN_BUDGET = 2048

        /** Approximate characters per token for estimation. */
        private const val CHARS_PER_TOKEN = 4

    }
}
