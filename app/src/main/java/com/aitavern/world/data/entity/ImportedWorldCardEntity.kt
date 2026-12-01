package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "imported_world_cards",
    indices = [Index(value = ["id"], unique = true)],
    foreignKeys = [ForeignKey(entity = WorldEntity::class, parentColumns = ["id"],
        childColumns = ["world_id"], onDelete = ForeignKey.CASCADE)],
)
data class ImportedWorldCardEntity(
    @PrimaryKey @ColumnInfo(name = "world_id") val worldId: String,
    @Embedded val card: CharacterEntity,
)
