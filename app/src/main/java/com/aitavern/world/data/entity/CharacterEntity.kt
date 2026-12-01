package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Library character template.
 *
 * Represents a reusable character definition that can be instantiated
 * into one or more worlds via [WorldCharacterEntity].
 */
@Serializable
@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "personality")
    val personality: String,

    @ColumnInfo(name = "scenario")
    val scenario: String,

    @ColumnInfo(name = "first_message")
    val firstMessage: String,

    @ColumnInfo(name = "example_dialogue")
    val exampleDialogue: String,

    @ColumnInfo(name = "system_prompt")
    val systemPrompt: String? = null,

    /** JSON-encoded character book data. */
    @ColumnInfo(name = "character_book")
    val characterBook: String? = null,

    @ColumnInfo(name = "avatar_path")
    val avatarPath: String? = null,

    /** Comma-separated tag list. */
    @ColumnInfo(name = "tags")
    val tags: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,

    /** Original V1/V2/V3 card, including unknown and extension fields. Never executed. */
    @ColumnInfo(name = "source_json")
    val sourceJson: String? = null,
)
