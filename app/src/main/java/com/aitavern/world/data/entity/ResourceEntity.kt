package com.aitavern.world.data.entity

import androidx.room.*

/**
 * Generic resource tracking for the resource library system.
 * Tracks what resources exist, their types, and metadata.
 */
@Entity(
    tableName = "resources",
    indices = [
        Index(value = ["resourceType"]),
        Index(value = ["resourceType", "sourceId"])
    ]
)
data class ResourceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "resourceType")
    val resourceType: String, // CHARACTER, MODULE, WORLDBOOK, PRESET, MAP, ITEM, QUEST, NPC

    @ColumnInfo(name = "sourceId")
    val sourceId: String, // ID of the actual entity

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String?,

    @ColumnInfo(name = "tags")
    val tags: String, // comma-separated

    @ColumnInfo(name = "metadata")
    val metadata: String?, // JSON

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
