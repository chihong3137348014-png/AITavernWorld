package com.aitavern.world.data.repository

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.aitavern.world.data.importexport.CompatibilityInspection
import com.aitavern.world.domain.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** A bounded, local journal. Never accepts request/response bodies or exception messages. */
@Singleton
class DiagnosticRepository @Inject constructor(@ApplicationContext context: Context) {
    private val appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }.getOrDefault("未知")
    private val file = AtomicFile(File(context.noBackupFilesDir, "diagnostics/events.json"))
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private var loaded = false
    private val lock = Any()
    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events = _events.asStateFlow()
    val storageError = MutableStateFlow<String?>(null)

    suspend fun load() = withContext(Dispatchers.IO) { synchronized(lock) { loadLocked() } }
    private fun loadLocked() {
        if (loaded) return
        loaded = true
        try {
            if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return
            file.openRead().use { input ->
                val bytes = ByteArray(MAX_BYTES + 1)
                var size = 0
                while (size < bytes.size) { val count = input.read(bytes, size, bytes.size - size); if (count < 0) break; size += count }
                require(size <= MAX_BYTES) { "oversized" }
                _events.value = json.decodeFromString<List<DiagnosticEvent>>(String(bytes, 0, size, Charsets.UTF_8)).takeLast(MAX_EVENTS).map { it.sanitized() }
            }
        } catch (_: Exception) { storageError.value = "日志暂时无法读取。清空日志后可重新收集；世界和聊天不受影响。" }
    }
    suspend fun append(event: DiagnosticEvent): Boolean = withContext(Dispatchers.IO) { appendNow(event) }
    private fun appendNow(event: DiagnosticEvent): Boolean = synchronized(lock) {
        loadLocked()
        if (storageError.value != null) return@synchronized false
        val safe = event.copy(appVersion = appVersion, build = BUILD_LABEL, androidApi = Build.VERSION.SDK_INT).sanitized()
        if (safe.fingerprint != null && _events.value.any { it.fingerprint == safe.fingerprint }) return@synchronized true
        var next = (_events.value + safe).takeLast(MAX_EVENTS)
        var bytes = json.encodeToString(next).toByteArray(Charsets.UTF_8)
        while (bytes.size > MAX_BYTES && next.size > 1) { next = next.drop(1); bytes = json.encodeToString(next).toByteArray(Charsets.UTF_8) }
        try {
            require(bytes.size <= MAX_BYTES)
            file.baseFile.parentFile?.mkdirs()
            val stream = file.startWrite()
            try { stream.write(bytes); file.finishWrite(stream) } catch (error: Exception) { file.failWrite(stream); throw error }
            _events.value = next
            true
        } catch (_: Exception) { storageError.value = "日志暂时无法保存，请检查剩余空间。"; false }
    }
    suspend fun clear() = withContext(Dispatchers.IO) { synchronized(lock) {
        try { file.delete(); check(!file.baseFile.exists()); _events.value = emptyList(); loaded = true; storageError.value = null }
        catch (_: Exception) { storageError.value = "日志未能清空，请稍后重试。" }
    } }
    suspend fun exportJson(): String = withContext(Dispatchers.IO) { synchronized(lock) {
        loadLocked(); check(storageError.value == null) { "日志无法读取，请先处理页面上的提示。" }
        json.encodeToString(_events.value.map { it.sanitized() })
    } }
    suspend fun failure(stage: String, error: Throwable, role: String? = null, world: String? = null, branch: String? = null) {
        if (error is CancellationException) return
        val macro = generateSequence(error) { it.cause }.take(6).filterIsInstance<MacroCompatibilityException>().firstOrNull()
        val budget = generateSequence(error) { it.cause }.take(6).filterIsInstance<PromptBudgetExceeded>().firstOrNull()?.report
        val (code, summary) = when {
            budget != null -> "PROMPT_BUDGET_EXCEEDED" to "系统指令与当前输入超过预设上限，未发送模型请求。"
            macro != null -> "UNRESOLVED_MACROS" to "宏尚未解析，生成已停止；请查看下方宏来源。"
            else -> "OPERATION_FAILED" to "操作未完成，请结合阶段和错误类型排查。"
        }
        append(DiagnosticEvent(stage = stage, code = code, summary = summary,
            role = role, worldRef = ref(world), branchRef = ref(branch), macros = macro?.problems.orEmpty(),
            exceptionType = error.javaClass.simpleName, frames = error.stackTrace.map { it.toString() },
            promptBudget = budget))
    }
    suspend fun aiError(role: String, code: String?) = append(DiagnosticEvent(stage = "AI_REQUEST", code = code?.uppercase()?.takeIf { it.matches(Regex("[A-Z0-9_]{1,60}")) } ?: "AI_ERROR",
        summary = "模型请求失败。未保存连接地址、密钥或请求正文。", role = role))
    suspend fun macroWarnings(problems: List<MacroProblem>) {
        for ((reason, entries) in problems.groupBy { it.reason }) {
            val summary = when (reason) {
                MacroDiagnostics.PRESET_LITERAL_PRESERVED -> "内置预设本轮用到的未识别标记已保留原文，生成可以继续。"
                "UNSET_VARIABLE_EMPTY" -> "未赋值的聊天变量按酒馆规则展开为空文字；未编造变量值。"
                else -> continue
            }
            append(DiagnosticEvent(severity = "WARNING", stage = "CHAT_PREPARE", code = reason,
                summary = summary, role = "Ason", macros = entries.take(MacroDiagnostics.MAX_PROBLEMS)))
        }
    }
    suspend fun compatibility(report: CompatibilityInspection) {
        if (report.warnings.isNotEmpty() || report.macros.isNotEmpty()) append(DiagnosticEvent(severity = "WARNING", stage = "IMPORT_CHECK",
            code = "IMPORT_COMPATIBILITY", summary = "导入资料有 ${report.warnings.size} 项兼容提示，宏详情见下方。", macros = report.macros))
    }
    suspend fun output(text: String, world: String, branch: String, message: String) {
        if (!text.contains("{{")) return
        val macros = MacroDiagnostics.find(text, "MODEL_OUTPUT", message).map { it.copy(reason = "UNEXPANDED_OUTPUT") }
        val signature = macros.map { listOf(it.macro, DiagnosticEvent.safe(it.variable.orEmpty(), 80), it.field) }.toString()
        if (macros.isNotEmpty()) append(DiagnosticEvent(severity = "WARNING", stage = "CHAT_DISPLAY", code = "UNEXPANDED_OUTPUT",
            summary = "聊天正文中仍有宏原文；仅记录现象，不执行正文中的宏。", role = "Ason", worldRef = ref(world), branchRef = ref(branch),
            macros = macros, fingerprint = "output:" + ref("$world/$branch/$message/$signature")))
    }
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { appendNow(DiagnosticEvent(stage = "APP_CRASH", code = "UNCAUGHT_EXCEPTION", summary = "应用异常退出，已保存错误类型与应用内调用位置。",
                exceptionType = error.javaClass.simpleName, frames = error.stackTrace.map { it.toString() })) }
            finally { previous.uncaughtException(thread, error) }
        }
    }
    private fun ref(value: String?) = value?.takeIf { it.isNotBlank() }?.let { input ->
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }
    companion object {
        private val BUILD_LABEL = com.aitavern.world.BuildConfig.DIAGNOSTIC_BUILD
        const val MAX_EVENTS = 200
        const val MAX_BYTES = 384 * 1024
    }
}
