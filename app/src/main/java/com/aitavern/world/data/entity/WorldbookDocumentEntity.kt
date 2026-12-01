package com.aitavern.world.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Complete imported book, including empty books and unknown top-level settings. */
@Serializable
@Entity(tableName = "worldbook_documents")
data class WorldbookDocumentEntity(
    @PrimaryKey val id: String,
    val worldId: String,
    val name: String,
    val sourceJson: String,
    val entryIds: String,
    val updatedAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "NULL") val sourceBookId: String? = null
)
