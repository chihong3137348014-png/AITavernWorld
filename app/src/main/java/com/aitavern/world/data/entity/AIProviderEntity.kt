package com.aitavern.world.data.entity

import androidx.room.*
import kotlinx.serialization.Serializable

/**
 * AI Provider configuration.
 * Users can configure multiple providers with their own API keys and settings.
 */
@Serializable
@Entity(tableName = "ai_providers")
data class AIProviderEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "providerType")
    val providerType: String, // OPENAI, ANTHROPIC, GEMINI, OPENAI_COMPATIBLE, CUSTOM

    @ColumnInfo(name = "apiBaseUrl")
    val apiBaseUrl: String,

    @ColumnInfo(name = "apiKeyEncrypted")
    val apiKeyEncrypted: String, // Encrypted API key

    @ColumnInfo(name = "defaultModel")
    val defaultModel: String?,

    @ColumnInfo(name = "availableModels")
    val availableModels: String?, // JSON array of model names

    @ColumnInfo(name = "customHeaders")
    val customHeaders: String?, // JSON key-value pairs

    @ColumnInfo(name = "extraParams")
    val extraParams: String?, // JSON provider-specific parameters

    @ColumnInfo(name = "isMainAI")
    val isMainAI: Boolean = false,

    @ColumnInfo(name = "isSubAI")
    val isSubAI: Boolean = false,

    @ColumnInfo(name = "isEnabled")
    val isEnabled: Boolean = true,

    @ColumnInfo(name = "createdAt")
    val createdAt: Long,

    @ColumnInfo(name = "updatedAt")
    val updatedAt: Long
)
