package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Instance of a library character placed into a specific world.
 *
 * Links a [CharacterEntity] to a world and carries per-instance
 * overrides / runtime state serialised as JSON in [instanceData].
 */
@Serializable
@Entity(
    tableName = "world_characters",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["character_id"]),
        Index(value = ["world_id", "character_id"], unique = true),
    ],
)
data class WorldCharacterEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "character_id")
    val characterId: String,

    /** JSON-encoded instance overrides and runtime state. */
    @ColumnInfo(name = "instance_data")
    val instanceData: String,

    @ColumnInfo(name = "is_active", defaultValue = "1")
    val isActive: Boolean = true,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
