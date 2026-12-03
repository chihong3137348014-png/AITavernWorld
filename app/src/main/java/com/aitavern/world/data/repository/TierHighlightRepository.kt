package com.aitavern.world.data.repository

import android.content.Context
import com.aitavern.world.domain.model.TierSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TierHighlightRepository @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("tier_highlights", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val current = MutableStateFlow(preferences.all.mapNotNull { (key, value) ->
        if (value !is String || (key != GLOBAL && !key.startsWith(WORLD))) null
        else runCatching { key to json.decodeFromString<TierSettings>(value).also(TierSettings::validate) }.getOrNull()
    }.toMap())
    val settings = current.asStateFlow()

    fun global(values: Map<String, TierSettings>) = values[GLOBAL] ?: TierSettings()
    fun override(values: Map<String, TierSettings>, worldId: String) = values[WORLD + worldId]

    @Synchronized
    fun save(worldId: String?, settings: TierSettings?) {
        val key = if (worldId == null) GLOBAL else WORLD + worldId
        settings?.validate()
        val change = preferences.edit()
        if (settings == null) change.remove(key) else change.putString(key, json.encodeToString(settings))
        check(change.commit()) { "品阶高亮设置未保存，请重试" }
        current.value = if (settings == null) current.value - key else current.value + (key to settings)
    }

    private companion object {
        const val GLOBAL = "global"
        const val WORLD = "world:"
    }
}
