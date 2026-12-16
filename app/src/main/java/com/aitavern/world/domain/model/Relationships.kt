package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

/** Only the owner's STORY_EDIT can opt an NPC into a metric, assign its initial value or change its range. */
@Serializable
data class RelationshipRule(
    val personKey: String, val metric: String, val label: String,
    val min: Int, val max: Int, val value: Int, val enabled: Boolean = true
) {
    val key get() = RelationKey(personKey, metric)
}

/** Compare-and-set, not an unguarded delta. A reason is explanatory text, never an instruction. */
@Serializable
data class RelationshipChange(
    val eventId: String, val personKey: String, val metric: String,
    val before: Int, val after: Int, val reason: String = ""
) {
    val key get() = RelationKey(personKey, metric)
    val id get() = RelationEventKey(key, eventId)
    val delta get() = after - before
}

data class RelationKey(val personKey: String, val metric: String)
data class RelationEventKey(val metricKey: RelationKey, val eventId: String)
data class RelationshipReceipt(
    val messageId: String, val personName: String, val label: String,
    val change: RelationshipChange, val manual: Boolean
)

data class RelationshipGroup(val receipts: List<RelationshipReceipt>) {
    val personKey get() = receipts.first().change.personKey
    val personName get() = receipts.first().personName
    val metric get() = receipts.first().change.metric
    val label get() = receipts.first().label
    val before get() = receipts.first().change.before
    val after get() = receipts.last().change.after
    val delta get() = after - before
    val changes get() = receipts.map { it.change }
}

data class RelationshipResult(
    val book: RelationshipBook, val accepted: List<RelationshipChange> = emptyList(),
    val rejected: Int = 0, val duplicates: Int = 0
)

/**
 * Projection local to one world's one branch. No global variable, external lookup or write during replay.
 * The row ID is only the current display anchor; an inherited branch assigns new IDs to copied rows.
 */
data class RelationshipBook(
    val rules: Map<RelationKey, RelationshipRule> = emptyMap(),
    val receipts: Map<RelationEventKey, RelationshipReceipt> = emptyMap()
) {
    fun current(personKey: String, metric: String): Int? = rules[RelationKey(personKey, metric)]?.value
    fun forPerson(personKey: String) = rules.values.filter { it.personKey == personKey }
    /** Suppress only exact, active duplicate labels in display/prompts. Raw archives stay intact. */
    fun trackedFields(personKey: String): Set<String> = buildSet {
        for (r in forPerson(personKey)) if (r.enabled) {
            add(r.metric); add(r.label)
            when (r.metric) {
                "affection" -> addAll(listOf("好感", "好感度"))
                "trust" -> addAll(listOf("信任", "信任度"))
                "loyalty" -> addAll(listOf("忠诚", "忠诚度"))
                "guard" -> addAll(listOf("戒备", "戒备度"))
                "reputation" -> addAll(listOf("声望", "声望值"))
            }
        }
    }
    fun inScene(messageId: String) = group(receipts.values.filter { it.messageId == messageId })
    fun byScene() = receipts.values.groupBy { it.messageId }.mapValues { group(it.value) }
    private fun group(rows: List<RelationshipReceipt>) =
        rows.groupBy { it.change.key }.values.map { RelationshipGroup(it) }

    fun configure(rule: RelationshipRule, people: Map<String, StoryPerson>): RelationshipBook {
        require(rule.personKey in people && KEY.matches(rule.personKey)) { "请先保存这位人物" }
        require(KEY.matches(rule.metric)) { "关系标识无效" }
        require(rule.label.length in 1..24 && rule.label.isNotBlank() && rule.label.trim() == rule.label &&
            rule.label.none { it.isISOControl() || it in "[]{}<>" }) { "名称须为 1～24 个可显示字符" }
        require(rule.min >= -LIMIT && rule.max <= LIMIT && rule.min < rule.max &&
            rule.value in rule.min..rule.max) { "上下限须在 ±1000000 之内，且包含当前值" }
        val old = rules[rule.key]
        require(old == null || old.value == rule.value) { "当前值已经变化，请重新打开；调整数值请用「记变化」" }
        val others = forPerson(rule.personKey).filterNot { it.metric == rule.metric }
        require(others.size < 16) { "每位人物最多设置 16 个关系指标" }
        require(others.none { it.label.equals(rule.label, ignoreCase = true) }) { "这位人物已有同名关系指标" }
        return copy(rules = rules + (rule.key to rule))
    }

    fun settle(changes: List<RelationshipChange>, people: Map<String, StoryPerson>,
        messageId: String, manual: Boolean = false): RelationshipResult {
        if (changes.isEmpty()) return RelationshipResult(this)
        if (changes.size > 24 || messageId.isBlank()) return RelationshipResult(this, rejected = changes.size)
        val next = rules.toMutableMap()
        val added = linkedMapOf<RelationEventKey, RelationshipReceipt>()
        var rejected = 0
        var duplicates = 0
        for (change in changes) {
            val rule = next[change.key]
            val name = people[change.personKey]?.name
            val existing = added[change.id] ?: receipts[change.id]
            when {
                existing != null -> if (existing.change == change) duplicates++ else rejected++
                name.isNullOrBlank() || rule == null || !rule.enabled ||
                    !EVENT.matches(change.eventId) || change.reason.length > 160 ||
                    change.reason.any { it.isISOControl() } ||
                    change.before != rule.value || change.after == change.before ||
                    change.after !in rule.min..rule.max -> rejected++
                else -> {
                    next[change.key] = rule.copy(value = change.after)
                    added[change.id] = RelationshipReceipt(messageId, name, rule.label, change, manual)
                }
            }
        }
        return RelationshipResult(if (added.isEmpty()) this else copy(rules = next, receipts = receipts + added),
            added.values.map { it.change }, rejected, duplicates)
    }

    companion object {
        const val LIMIT = 1_000_000
        private val KEY = Regex("[a-z][a-z0-9_-]{0,63}")
        private val EVENT = Regex("[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,79}")
    }
}
