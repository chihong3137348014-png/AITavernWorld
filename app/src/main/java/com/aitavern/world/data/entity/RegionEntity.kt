package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Represents a named region drawn on a [MapEntity].
 *
 * Regions group locations into a coherent area (a kingdom, a district, a biome)
 * and carry presentation data — boundary polygons, colours, labels — that the
 * map renderer consumes directly.
 *
 * [regionData] is stored as a JSON object string.
 */
@Entity(
    tableName = "regions",
    indices = [
        Index(value = ["world_id"]),
        Index(value = ["map_id"]),
    ],
)
data class RegionEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    /**
     * The map this region is drawn on.
     */
    @ColumnInfo(name = "map_id")
    val mapId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String,

    /**
     * Region payload stored as a JSON object string.
     * Carries the boundary geometry and rendering hints for this area.
     * Example: `{"points":[{"x":0,"y":0}],"color":"#3F51B5"}`
     */
    @ColumnInfo(name = "region_data")
    val regionData: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/**
 * Serializable model for the [RegionEntity.regionData] JSON field.
 *
 * [points] form the boundary polygon in map space; [color] is an optional
 * ARGB hex string used when rendering the region.
 */
@Serializable
data class RegionData(
    val points: List<RegionPoint> = emptyList(),
    val color: String? = null,
    val label: String? = null,
)

/**
 * A single vertex of a [RegionData] boundary polygon.
 */
@Serializable
data class RegionPoint(
    val x: Float,
    val y: Float,
)
