package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * Represents a variable in the world state system.
 * Variables are scoped: GLOBAL (resource library), WORLD, LOCATION, CHARACTER, NPC, MODULE, TEMPORARY.
 */
@Serializable
@Entity(
    tableName = "variables",
    indices = [
        Index(value = ["worldId"]),
        Index(value = ["worldId", "scope"]),
        Index(value = ["worldId", "scope", "scopeId"]),
        Index(value = ["worldId", "name"], unique = true)
    ]
)
data class VariableEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "worldId")
    val worldId: String,

    @ColumnInfo(name = "name")
    val name: String, // e.g. "player.gold", "relationship.alice"

    @ColumnInfo(name = "scope")
    val scope: String, // GLOBAL, WORLD, LOCATION, CHARACTER, NPC, MODULE, TEMPORARY

    @ColumnInfo(name = "scopeId")
    val scopeId: String?, // ID of the scoped entity (characterId, locationId, etc.)

    @ColumnInfo(name = "valueType")
    val valueType: String, // STRING, NUMBER, BOOLEAN, ARRAY, OBJECT

    @ColumnInfo(name = "value")
    val value: String, // Stored as JSON string

    @ColumnInfo(name = "description")
    val description: String?,

    @ColumnInfo(name = "metadata")
    val metadata: String?, // JSON

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
