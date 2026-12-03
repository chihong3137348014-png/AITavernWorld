package com.aitavern.world.domain.engine.worldbook

import android.content.Context
import androidx.javascriptengine.JavaScriptSandbox
import androidx.javascriptengine.IsolateStartupParameters
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.data.repository.CardScriptRepository
import com.aitavern.world.domain.engine.worldstate.StoryProjector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

internal data class WorldbookTemplateResult(val text: String? = null, val error: String? = null)

@Singleton
class WorldbookTemplates @Inject constructor(@ApplicationContext private val context: Context) {
    private val worker = Mutex()
    private val bundle by lazy {
        val ejs = context.assets.open("app/vendor/ejs-7.0.1.min.js").bufferedReader().use { it.readText() }
        val bridge = context.assets.open("app/worldbook-template.js").bufferedReader().use { it.readText() }
        // The browser bundle falls back to `this`, which is undefined in strict sandbox code.
        "((self) => {\n$ejs\n})(globalThis);\n$bridge"
    }

    internal suspend fun render(entry: WorldbookEntryEntity, variables: JsonObject?): WorldbookTemplateResult = worker.withLock {
        val input = JsonObject(mapOf("template" to JsonPrimitive(entry.content), "variables" to (variables ?: JsonObject(emptyMap()))))
        val invocation = "\nrenderWorldbookTemplate(${JsonPrimitive(input.toString())});"
        if (invocation.toByteArray().size > 192 * 1024) return@withLock WorldbookTemplateResult(error = "条目或变量过长")
        try {
            val raw = runInterruptible(Dispatchers.IO) {
                if (!JavaScriptSandbox.isSupported()) return@runInterruptible null
                val connection = JavaScriptSandbox.createConnectedInstanceAsync(context)
                val sandbox = try {
                    connection.get(2, TimeUnit.SECONDS)
                } catch (error: Exception) {
                    if (!connection.cancel(true) && connection.isDone) runCatching { connection.get().close() }
                    throw error
                }
                sandbox.use {
                    val isolate = if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                        sandbox.createIsolate(IsolateStartupParameters().apply { setMaxHeapSizeBytes(32L * 1024 * 1024) })
                    } else sandbox.createIsolate()
                    isolate.use { it.evaluateJavaScriptAsync(bundle + invocation).get(1500, TimeUnit.MILLISECONDS) }
                }
            } ?: return@withLock WorldbookTemplateResult(error = "当前 Android 网页组件不支持独立模板执行")
            val result = Json.parseToJsonElement(raw) as? JsonObject
            val text = (result?.get("text") as? JsonPrimitive)?.contentOrNull
            val failure = when {
                text != null -> null
                (result?.get("error") as? JsonPrimitive)?.contentOrNull == "length" -> "模板输出过长"
                else -> "模板无法求值，请检查条目语法"
            }
            WorldbookTemplateResult(text = text, error = failure)
        } catch (error: CancellationException) { throw error }
        catch (_: TimeoutException) { WorldbookTemplateResult(error = "模板执行超时") }
        catch (_: Exception) { WorldbookTemplateResult(error = "模板执行未完成") }
    }

    companion object {
        private val statusBlock = Regex("<status_current_variables>\\s*(.*?)\\s*</status_current_variables>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val calendar = Regex("^(?:0?1\\s*[.、:：-]?\\s*)?\\[mvu_plot]\\s*学园大事件日历$", RegexOption.IGNORE_CASE)
        private val variableList = Regex("^(?:0?3\\s*[.、:：-]?\\s*)?变量列表$")

        internal fun supports(entry: WorldbookEntryEntity): Boolean {
            if ("<%" !in entry.content) return false
            val title = entry.name.substringAfterLast(" · ").trim()
            return calendar.matches(title) || variableList.matches(title) &&
                entry.content.contains("<status_current_variables>", ignoreCase = true)
        }

        internal fun statusText(rendered: String): String = statusBlock.find(rendered)?.groupValues?.get(1) ?: rendered.trim()

        internal fun variables(message: MessageEntity): JsonObject? =
            (StoryProjector.metadata(message)[CardScriptRepository.MESSAGE_STATE] as? JsonObject)
                ?.takeIf { it["stat_data"] is JsonObject }
    }
}
