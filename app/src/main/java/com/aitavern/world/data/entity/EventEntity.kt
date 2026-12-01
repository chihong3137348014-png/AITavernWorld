package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * Represents a permanent world event.
 * Events are permanent records - NOT temporary Toast messages.
 * They form part of the world timeline.
 */
@Serializable
@Entity(
    tableName = "events",
    indices = [
        Index(value = ["worldId"]),
        Index(value = ["worldId", "eventType"]),
        Index(value = ["worldId", "createdAt"])
    ]
)
data class EventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "worldId")
    val worldId: String,

    @ColumnInfo(name = "branchId")
    val branchId: String?, // Which chat branch this event belongs to

    @ColumnInfo(name = "eventType")
    val eventType: String, // PURCHASE, MOVEMENT, RELATIONSHIP_CHANGE, QUEST, COMBAT, etc.

    @ColumnInfo(name = "actorId")
    val actorId: String?, // Who triggered it

    @ColumnInfo(name = "actorType")
    val actorType: String?, // PLAYER, CHARACTER, NPC, SYSTEM, MODULE

    @ColumnInfo(name = "data")
    val data: String, // JSON structured event data

    @ColumnInfo(name = "displayText")
    val displayText: String, // Human-readable text

    @ColumnInfo(name = "displayHtml")
    val displayHtml: String?, // Optional HTML rendering

    @ColumnInfo(name = "relatedMessageId")
    val relatedMessageId: String?, // The message that triggered this event

    @ColumnInfo(name = "isProcessed")
    val isProcessed: Boolean = true,

    @ColumnInfo(name = "createdAt")
    val createdAt: Long
)
