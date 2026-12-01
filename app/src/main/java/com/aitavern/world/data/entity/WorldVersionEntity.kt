package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "world_versions",
    foreignKeys = [
        ForeignKey(
            entity = WorldEntity::class,
            parentColumns = ["id"],
            childColumns = ["world_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorldStateEntity::class,
            parentColumns = ["id"],
            childColumns = ["world_state_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["world_state_id"]),
        Index(value = ["world_id", "version"], unique = true)
    ]
)
@Serializable
data class WorldVersionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    
    @ColumnInfo(name = "world_id")
    val worldId: String,
    
    @ColumnInfo(name = "world_state_id")
    val worldStateId: String,
    
    @ColumnInfo(name = "version")
    val version: Int,
    
    @ColumnInfo(name = "description")
    val description: String?,
    
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    
    @ColumnInfo(name = "created_by")
    val createdBy: String
)
