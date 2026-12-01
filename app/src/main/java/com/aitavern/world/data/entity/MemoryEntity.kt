package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * Represents a memory entry within a world.
 * Memories are world-isolated - no cross-world leakage.
 */
@Serializable
@Entity(
    tableName = "memories",
    indices = [
        Index(value = ["worldId"]),
        Index(value = ["worldId", "memoryType"]),
        Index(value = ["worldId", "characterId"]),
        Index(value = ["importance"], orders = [Index.Order.DESC])
    ]
)
data class MemoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "worldId")
    val worldId: String,

    @ColumnInfo(name = "memoryType")
    val memoryType: String, // SHORT_TERM, LONG_TERM, WORLD, CHARACTER, IMPORTANT_EVENT

    @ColumnInfo(name = "characterId")
    val characterId: String?, // null for world memories

    @ColumnInfo(name = "content")
    val content: String,

    @ColumnInfo(name = "summary")
    val summary: String?,

    @ColumnInfo(name = "importance")
    val importance: Int, // 0-100

    @ColumnInfo(name = "tags")
    val tags: String, // JSON array

    @ColumnInfo(name = "relatedMessageIds")
    val relatedMessageIds: String?, // JSON array of message IDs

    @ColumnInfo(name = "isArchived")
    val isArchived: Boolean = false,

    @ColumnInfo(name = "tokenCount")
    val tokenCount: Int = 0,

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
