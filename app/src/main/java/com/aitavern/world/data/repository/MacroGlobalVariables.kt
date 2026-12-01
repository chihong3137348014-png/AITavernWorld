package com.aitavern.world.data.repository

import android.content.Context
import com.aitavern.world.domain.engine.prompt.PresetMacroSession
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MacroGlobalVariables @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("sillytavern_global_variables", Context.MODE_PRIVATE)

    @Synchronized
    fun read(): Map<String, String> =
        preferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    @Synchronized
    fun commit(session: PresetMacroSession) {
        if (!session.hasGlobalChanges) return
        val previous = read()
        val next = previous.toMutableMap()
        session.applyGlobalChanges(next)
        val editor = preferences.edit()
        (previous.keys - next.keys).forEach { editor.remove(it) }
        next.forEach { (key, value) -> if (previous[key] != value) editor.putString(key, value) }
        editor.apply()
    }
}
