package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A single message within a chat conversation.
 *
 * Messages belong to a specific [ChatBranchEntity] and may reference
 * a parent message to form a conversation tree. The [role] field
 * distinguishes user input, assistant responses, system messages, and
 * world events.
 */
@Serializable
@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["branch_id"]),
        Index(value = ["parent_message_id"]),
        Index(value = ["character_id"]),
        Index(value = ["created_at"]),
    ],
)
data class MessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "branch_id")
    val branchId: String,

    @ColumnInfo(name = "parent_message_id")
    val parentMessageId: String? = null,

    /** Message role: USER, ASSISTANT, SYSTEM, or EVENT. */
    @ColumnInfo(name = "role")
    val role: String,

    /** Character ID for multi-character conversations (null for user messages). */
    @ColumnInfo(name = "character_id")
    val characterId: String? = null,

    @ColumnInfo(name = "content")
    val content: String,

    /** JSON-encoded message metadata (generation params, tokens, etc.). */
    @ColumnInfo(name = "metadata")
    val metadata: String? = null,

    @ColumnInfo(name = "is_deleted", defaultValue = "0")
    val isDeleted: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
