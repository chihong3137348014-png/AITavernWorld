package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Represents a navigable map belonging to a world.
 *
 * A map holds the graph structure — nodes and the connections between them —
 * that describes how locations relate spatially. A single world may own
 * multiple maps (e.g., a surface map and an underground map).
 *
 * [mapData] is stored as a JSON object string.
 */
@Serializable
@Entity(
    tableName = "maps",
    indices = [
        Index(value = ["world_id"]),
    ],
)
data class MapEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "world_id")
    val worldId: String,

    @ColumnInfo(name = "name")
    val name: String,

    /**
     * The map graph stored as a JSON object string.
     * Contains the node set and the edges/connections between nodes.
     * Example: `{"nodes":[...],"edges":[...]}`
     */
    @ColumnInfo(name = "map_data")
    val mapData: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/**
 * Serializable model for the [MapEntity.mapData] JSON field.
 *
 * [nodes] identify the locations a travel can reach; [edges] describe the
 * traversable connections between them.
 */
@Serializable
data class MapGraph(
    val nodes: List<MapNode> = emptyList(),
    val edges: List<MapEdge> = emptyList(),
)

/**
 * A single node in the [MapGraph], pointing at a location entity.
 */
@Serializable
data class MapNode(
    val locationId: String,
    val x: Float = 0f,
    val y: Float = 0f,
)

/**
 * A traversable connection between two nodes in the [MapGraph].
 */
@Serializable
data class MapEdge(
    val fromLocationId: String,
    val toLocationId: String,
    val bidirectional: Boolean = true,
    val label: String? = null,
)
