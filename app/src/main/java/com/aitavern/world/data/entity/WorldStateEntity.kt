package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "world_states",
    foreignKeys = [
        ForeignKey(
            entity = WorldEntity::class,
            parentColumns = ["id"],
            childColumns = ["world_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["world_id", "version"], unique = true)
    ]
)
@Serializable
data class WorldStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    
    @ColumnInfo(name = "world_id")
    val worldId: String,
    
    @ColumnInfo(name = "state_data")
    val stateData: String, // JSON string of all world state
    
    @ColumnInfo(name = "version")
    val version: Int,
    
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
