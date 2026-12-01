package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * Module prototype in the resource library.
 * Modules are installed into worlds as WorldModuleEntity instances.
 */
@Serializable
@Entity(
    tableName = "modules",
    indices = [Index(value = ["moduleType"])]
)
data class ModuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "moduleType")
    val moduleType: String, // INVENTORY, SHOP, QUEST, ECONOMY, COMBAT, CRAFTING, CUSTOM

    @ColumnInfo(name = "version")
    val version: String, // semver

    @ColumnInfo(name = "author")
    val author: String?,

    @ColumnInfo(name = "manifest")
    val manifest: String, // JSON: permissions, dependencies, entry points

    @ColumnInfo(name = "dataSchema")
    val dataSchema: String?, // JSON Schema for module data

    @ColumnInfo(name = "uiDefinition")
    val uiDefinition: String?, // JSON or HTML

    @ColumnInfo(name = "code")
    val code: String?, // JavaScript code

    @ColumnInfo(name = "html")
    val html: String?, // Custom HTML UI

    @ColumnInfo(name = "css")
    val css: String?, // Custom CSS

    @ColumnInfo(name = "promptContributions")
    val promptContributions: String?, // JSON: what this module adds to prompts

    @ColumnInfo(name = "eventHandlers")
    val eventHandlers: String?, // JSON: event type -> handler mapping

    @ColumnInfo(name = "tags")
    val tags: String, // comma-separated

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
