package com.aitavern.world.data.repository

import android.content.Context
import com.aitavern.world.domain.model.ReplyDisplaySettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReplyDisplayRepository @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("reply_display", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutableSettings = MutableStateFlow(ReplyDisplaySettings())
    private val mutableError = MutableStateFlow<String?>(null)
    val settings = mutableSettings.asStateFlow()
    val error = mutableError.asStateFlow()
    init {
        try {
            preferences.getString("rules", null)?.let {
                require(it.length <= 32000)
                mutableSettings.value = json.decodeFromString<ReplyDisplaySettings>(it).also { value -> value.validate() }
            }
        } catch (_: Exception) { mutableError.value = "隐藏规则读取失败，暂时未应用规则。保存后可恢复。" }
    }
    @Synchronized fun save(settings: ReplyDisplaySettings) {
        settings.validate()
        check(preferences.edit().putString("rules", json.encodeToString(settings)).commit()) { "隐藏规则保存失败" }
        mutableSettings.value = settings
        mutableError.value = null
    }
}
