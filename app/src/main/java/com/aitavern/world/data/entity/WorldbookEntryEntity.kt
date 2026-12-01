package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A single Worldbook / Lorebook entry.
 *
 * Field names mirror SillyTavern's `newWorldInfoEntryDefinition` so that
 * imported ST cards / lorebooks map 1:1 without translation loss.
 * See public/scripts/world-info.js in the ST source for reference.
 *
 * Activation logic:
 *  - If [isConstant] = true, always injected.
 *  - Otherwise, keys are scanned in the last [scanDepth] messages.
 *  - If [selective] = true, secondary keys must also match (per [selectiveLogic]).
 *  - [probability] roll decides inclusion when [useProbability] = true.
 *  - [sticky] keeps the entry injected for N messages after a trigger.
 *  - [cooldown] / [delay] implement activation gating.
 */
@Serializable
@Entity(
    tableName = "worldbook_entries",
    indices = [Index(value = ["world_id"])],
)
data class WorldbookEntryEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    /** ST: comment — human-readable label in the editor. */
    @ColumnInfo(name = "name")
    val name: String,

    /** ST: content — the text injected into the prompt. */
    @ColumnInfo(name = "content")
    val content: String,

    /** ST: key — primary keywords (JSON array of strings). */
    @ColumnInfo(name = "keys")
    val keys: String,

    /** ST: keysecondary — secondary keywords (JSON array). */
    @ColumnInfo(name = "secondary_keys")
    val secondaryKeys: String? = null,

    /** ST: constant — always inject. */
    @ColumnInfo(name = "is_constant", defaultValue = "0")
    val isConstant: Boolean = false,

    /** ST: selective — require secondary key match. */
    @ColumnInfo(name = "selective", defaultValue = "1")
    val selective: Boolean = true,

    /** ST: selectiveLogic — 0=AND_ANY, 1=ALL_OF_SECONDARY, 2=NOT_ALL_OF_SECONDARY, 3=NOT_ALL_OF_PRIMARY. */
    @ColumnInfo(name = "selective_logic", defaultValue = "0")
    val selectiveLogic: Int = 0,

    /** ST: order — insertion order (higher = injected later / closer to chat history). */
    @ColumnInfo(name = "priority", defaultValue = "100")
    val priority: Int = 100,

    /**
     * ST: position — 0=before char defs, 1=after char defs, 2=@ depth, 3=@ chat start, 4=@ chat end.
     * We store as string for flexibility.
     */
    @ColumnInfo(name = "insertion_position", defaultValue = "before_char")
    val insertionPosition: String = "before_char",

    /** ST: depth — when position=2, how many messages from the end to inject. */
    @ColumnInfo(name = "depth", defaultValue = "4")
    val depth: Int = 4,

    /** ST: scan_depth — per-entry override of how many messages to scan. */
    @ColumnInfo(name = "scan_depth", defaultValue = "2")
    val scanDepth: Int = 2,

    /** ST: budget / token budget — cap for this entry. */
    @ColumnInfo(name = "token_budget")
    val tokenBudget: Int? = null,

    /** ST: disable — soft-off toggle. */
    @ColumnInfo(name = "is_enabled", defaultValue = "1")
    val isEnabled: Boolean = true,

    /** ST: probability — 0..100, chance to inject when triggered. */
    @ColumnInfo(name = "probability", defaultValue = "100")
    val probability: Int = 100,

    /** ST: useProbability — whether to roll probability. */
    @ColumnInfo(name = "use_probability", defaultValue = "1")
    val useProbability: Boolean = true,

    /** ST: sticky — messages to keep injecting after trigger. */
    @ColumnInfo(name = "sticky")
    val sticky: Int? = null,

    /** ST: cooldown — messages to wait before re-activating. */
    @ColumnInfo(name = "cooldown")
    val cooldown: Int? = null,

    /** ST: delay — messages to wait after trigger before injecting. */
    @ColumnInfo(name = "delay")
    val delay: Int? = null,

    /** ST: caseSensitive — per-entry match flag. */
    @ColumnInfo(name = "case_sensitive")
    val caseSensitive: Boolean? = null,

    /** ST: matchWholeWords. */
    @ColumnInfo(name = "match_whole_words")
    val matchWholeWords: Boolean? = null,

    /** ST: preventRecursion — don't let other entries trigger this one. */
    @ColumnInfo(name = "prevent_recursion", defaultValue = "0")
    val preventRecursion: Boolean = false,

    /** ST: excludeRecursion. */
    @ColumnInfo(name = "exclude_recursion", defaultValue = "0")
    val excludeRecursion: Boolean = false,

    /** ST: delayUntilRecursion — wait this many recursive levels. */
    @ColumnInfo(name = "delay_until_recursion")
    val delayUntilRecursion: Int? = null,

    /** ST: role — 0=system, 1=user, 2=assistant. */
    @ColumnInfo(name = "role", defaultValue = "0")
    val role: Int = 0,

    /** ST: group — entries with same group share scoring. */
    @ColumnInfo(name = "group_name")
    val group: String? = null,

    /** ST: groupOverride — only highest-scoring in group injects. */
    @ColumnInfo(name = "group_override", defaultValue = "0")
    val groupOverride: Boolean = false,

    /** ST: groupWeight — weight used in group scoring. */
    @ColumnInfo(name = "group_weight", defaultValue = "100")
    val groupWeight: Int = 100,

    /** ST: vectorized — embedding-based match (future). */
    @ColumnInfo(name = "vectorized", defaultValue = "0")
    val vectorized: Boolean = false,

    /** ST: addMemo — sticky note shown in chat. */
    @ColumnInfo(name = "add_memo", defaultValue = "0")
    val addMemo: Boolean = false,

    /** Extension data: ST extensions blob, custom fields. */
    @ColumnInfo(name = "metadata")
    val metadata: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Serializable
data class WorldbookKeysList(val keys: List<String>)

@Serializable
data class WorldbookEntryMetadata(val values: Map<String, String> = emptyMap())
