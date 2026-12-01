package com.aitavern.world

import android.app.Application
import android.util.Log
import com.aitavern.world.domain.engine.module.BuiltInModules
import com.aitavern.world.data.repository.BuiltInPresets
import com.aitavern.world.data.repository.BuiltInWorlds
import com.aitavern.world.data.repository.BuiltInGalleryInstaller
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application class for StarDream (星梦).
 */
@HiltAndroidApp
class AITavernApp : Application() {
    @Inject lateinit var diagnostics: com.aitavern.world.data.repository.DiagnosticRepository

    @Inject
    lateinit var builtInModules: BuiltInModules

    @Inject
    lateinit var builtInPresets: BuiltInPresets

    @Inject
    lateinit var builtInWorlds: BuiltInWorlds

    @Inject lateinit var builtInGallery: BuiltInGalleryInstaller

    override fun onCreate() {
        super.onCreate()
        diagnostics.installCrashHandler()
        Log.d(TAG, "星梦 StarDream application started")

        // Seed default built-in modules asynchronously
        CoroutineScope(Dispatchers.IO).launch {
            try { builtInGallery.install() }
            catch (e: Exception) { Log.e(TAG, "初始化内置图库失败", e) }
            try {
                builtInPresets.seed()
            } catch (e: Exception) {
                Log.e(TAG, "初始化内置预设失败", e)
            }
            try {
                builtInModules.seedDefaultModules()
                Log.d(TAG, "内置世界模块初始化完毕")
            } catch (e: Exception) {
                Log.e(TAG, "初始化内置模块失败: ${e.message}")
            }
            try {
                builtInWorlds.seed()
                Log.d(TAG, "黎光大陆初始世界导入完毕")
            } catch (e: Exception) {
                Log.e(TAG, "初始化黎光大陆失败: ${e.message}")
            }
        }
    }

    companion object {
        private const val TAG = "StarDreamApp"
    }
}
