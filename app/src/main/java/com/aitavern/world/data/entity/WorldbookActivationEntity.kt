package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Represents a conditional activation rule for a worldbook entry.
 *
 * Activation rules define complex conditions under which a worldbook entry
 * should be inserted into the conversation context. The [condition] field
 * stores a JSON-serialized condition tree that supports boolean logic
 * (AND, OR, NOT) over keyword and state predicates.
 *
 * Multiple activation entities can reference the same [entryId], allowing
 * entries to have alternative or layered activation strategies.
 */
@Serializable
@Entity(
    tableName = "worldbook_activations",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["entry_id"]),
    ],
)
data class WorldbookActivationEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "entry_id")
    val entryId: String,

    /**
     * JSON-serialized condition tree that determines when the associated
     * worldbook entry should activate.
     *
     * Example:
     * ```json
     * {
     *   "type": "and",
     *   "conditions": [
     *     { "type": "keyword", "value": "dragon" },
     *     { "type": "or", "conditions": [
     *       { "type": "keyword", "value": "cave" },
     *       { "type": "keyword", "value": "lair" }
     *     ]}
     *   ]
     * }
     * ```
     */
    @ColumnInfo(name = "condition")
    val condition: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

// ── Condition tree serialization models ──────────────────────────────────────

/**
 * Sealed hierarchy representing a node in the activation condition tree.
 *
 * Serialized using kotlinx.serialization with a [type] discriminator so
 * the JSON form is compact and human-readable.
 */
@Serializable
sealed interface ActivationCondition {

    /** Matches when a keyword appears in scanned messages. */
    @Serializable
    @SerialName("keyword")
    data class Keyword(
        val value: String,
        val caseSensitive: Boolean = false,
    ) : ActivationCondition

    /** Matches when **all** child conditions are true. */
    @Serializable
    @SerialName("and")
    data class And(
        val conditions: List<ActivationCondition>,
    ) : ActivationCondition

    /** Matches when **any** child condition is true. */
    @Serializable
    @SerialName("or")
    data class Or(
        val conditions: List<ActivationCondition>,
    ) : ActivationCondition

    /** Matches when the child condition is **false**. */
    @Serializable
    @SerialName("not")
    data class Not(
        val condition: ActivationCondition,
    ) : ActivationCondition
}
