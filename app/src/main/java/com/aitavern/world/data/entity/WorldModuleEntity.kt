package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * A module instance installed in a specific world.
 * Completely independent from the library prototype and other world instances.
 */
@Serializable
@Entity(
    tableName = "world_modules",
    indices = [
        Index(value = ["worldId"]),
        Index(value = ["worldId", "moduleId"], unique = true)
    ]
)
data class WorldModuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "worldId")
    val worldId: String,

    @ColumnInfo(name = "moduleId")
    val moduleId: String, // Reference to ModuleEntity.id (for tracking origin only)

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "version")
    val version: String,

    @ColumnInfo(name = "isEnabled")
    val isEnabled: Boolean = true,

    @ColumnInfo(name = "state")
    val state: String, // JSON: runtime state of this module instance

    @ColumnInfo(name = "config")
    val config: String, // JSON: instance-specific configuration

    @ColumnInfo(name = "instanceData")
    val instanceData: String, // Full module data snapshot

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
