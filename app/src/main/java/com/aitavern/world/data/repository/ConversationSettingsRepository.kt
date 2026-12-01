package com.aitavern.world.data.repository

import android.content.Context
import com.aitavern.world.domain.model.ConversationSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationSettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("conversation_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val current = MutableStateFlow(read("global") ?: ConversationSettings())
    val global = current.asStateFlow()
    private fun read(key: String): ConversationSettings? = preferences.getString(key, null)?.let {
        json.decodeFromString<ConversationSettings>(it).also(ConversationSettings::validate)
    }
    fun get(branchId: String): ConversationSettings = read("branch:$branchId") ?: global.value
    fun hasOverride(branchId: String) = preferences.contains("branch:$branchId")
    fun save(settings: ConversationSettings, branchId: String? = null) {
        settings.validate()
        require(preferences.edit().putString(if (branchId == null) "global" else "branch:$branchId", json.encodeToString(settings)).commit()) { "人设设置保存失败" }
        if (branchId == null) current.value = settings
    }
    fun reset(branchId: String) {
        require(preferences.edit().remove("branch:$branchId").commit()) { "无法恢复全局设置" }
    }
}
