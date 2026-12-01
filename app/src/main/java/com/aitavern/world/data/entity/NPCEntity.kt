package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * World-scoped non-player character.
 *
 * Unlike [WorldCharacterEntity], an NPC is defined inline within a
 * single world and does not reference the shared character library.
 */
@Serializable
@Entity(
    tableName = "npcs",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["location_id"]),
    ],
)
data class NPCEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "personality")
    val personality: String,

    @ColumnInfo(name = "location_id")
    val locationId: String? = null,

    @ColumnInfo(name = "is_active", defaultValue = "1")
    val isActive: Boolean = true,

    /** JSON-encoded NPC runtime state. */
    @ColumnInfo(name = "state")
    val state: String = "{}",

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
