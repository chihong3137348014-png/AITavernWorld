package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A conversation branch within a world.
 *
 * Branches allow forking a conversation from any [MessageEntity] to
 * explore alternative continuations. A branch with a non-null
 * [parentBranchId] was forked from that parent at the message
 * identified by [branchFromMessageId].
 */
@Serializable
@Entity(
    tableName = "chat_branches",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["parent_branch_id"]),
        Index(value = ["is_active"]),
    ],
)
data class ChatBranchEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    /** Parent branch this was forked from, if any. */
    @ColumnInfo(name = "parent_branch_id")
    val parentBranchId: String? = null,

    /** The message ID in the parent branch where the fork occurred. */
    @ColumnInfo(name = "branch_from_message_id")
    val branchFromMessageId: String? = null,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "is_active", defaultValue = "1")
    val isActive: Boolean = true,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
