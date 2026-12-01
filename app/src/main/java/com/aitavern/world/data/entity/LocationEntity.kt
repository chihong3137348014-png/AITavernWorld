package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Represents a location within a world.
 *
 * Locations form a hierarchy via [parentLocationId], enabling nested structures
 * such as World → Region → City → Building → Room.
 *
 * [properties] is stored as a JSON object string containing arbitrary
 * location-specific attributes (e.g., climate, population, available actions).
 */
@Serializable
@Entity(
    tableName = "locations",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["parent_location_id"]),
        Index(value = ["location_type"]),
    ],
)
data class LocationEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String,

    /**
     * Optional reference to a parent location for hierarchical nesting.
     * Null indicates a top-level location within the world.
     */
    @ColumnInfo(name = "parent_location_id")
    val parentLocationId: String? = null,

    /**
     * The category of this location within the hierarchy.
     * Expected values: WORLD, REGION, CITY, BUILDING, ROOM.
     */
    @ColumnInfo(name = "location_type")
    val locationType: String,

    /**
     * Extensible location attributes stored as a JSON object string.
     * Example: `{"climate":"temperate","population":5000}`
     */
    @ColumnInfo(name = "properties")
    val properties: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/**
 * Serializable model for the [LocationEntity.properties] JSON field.
 */
@Serializable
data class LocationProperties(
    val values: Map<String, String> = emptyMap(),
)
