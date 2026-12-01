package com.aitavern.world.presentation.viewmodel

import com.aitavern.world.data.entity.AIProviderEntity
import com.aitavern.world.domain.engine.ai.ProviderModels
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID

enum class ConnectionTemplate(val label: String, val type: String, val baseUrl: String) {
    DEEPSEEK("DeepSeek", "OPENAI_COMPATIBLE", "https://api.deepseek.com"),
    OPENAI("OpenAI", "OPENAI", "https://api.openai.com/v1"),
    ANTHROPIC("Claude", "ANTHROPIC", "https://api.anthropic.com"),
    GEMINI("Gemini", "GEMINI", "https://generativelanguage.googleapis.com"),
    COMPATIBLE("自定义兼容接口", "OPENAI_COMPATIBLE", "")
}

data class ConnectionDraft(
    val name: String = "DeepSeek", val type: String = "OPENAI_COMPATIBLE",
    val baseUrl: String = "https://api.deepseek.com", val apiKey: String = "",
    val model: String = "", val asMain: Boolean = false, val asSub: Boolean = false
) {
    override fun toString() = "ConnectionDraft(name=$name, type=$type, apiKey=<private>)"

    companion object {
        fun from(provider: AIProviderEntity) = ConnectionDraft(provider.name, provider.providerType,
            provider.apiBaseUrl, provider.apiKeyEncrypted, provider.defaultModel.orEmpty(), provider.isMainAI, provider.isSubAI)

        /** Imports one connection only; no worlds, save data or automatic network access. */
        fun importPrivate(text: String): ConnectionDraft {
            require(text.length <= 65_536) { "连接文件过大" }
            val obj = try { Json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject } catch (_: Exception) {
                throw IllegalArgumentException("连接文件格式不正确，请选择星梦连接 JSON")
            }
            fun field(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
            require(field("format") == "xingmeng-connection-v1") { "请选择星梦连接文件；此入口不会恢复全量备份" }
            val type = field("providerType")
            require(type in setOf("OPENAI", "OPENAI_COMPATIBLE", "CUSTOM", "ANTHROPIC", "GEMINI")) { "不支持此连接类型" }
            val draft = ConnectionDraft(field("name"), type, field("apiBaseUrl"), field("apiKey"), field("model"),
                (obj["useForMain"] as? JsonPrimitive)?.booleanOrNull == true, (obj["useForSub"] as? JsonPrimitive)?.booleanOrNull == true)
            require(draft.name.isNotBlank() && draft.apiKey.isNotBlank()) { "连接文件缺少名称或密钥" }
            return draft
        }
    }
}

data class ConnectionState(
    val draft: ConnectionDraft, val models: List<String> = emptyList(),
    val fetching: Boolean = false, val saving: Boolean = false, val error: String? = null,
    val verified: Boolean = false
) {
    val canSave get() = verified && !fetching && !saving && draft.name.isNotBlank() && draft.model in models
}

/** One editor owns one request; changes invalidate verification before a stale response can arrive. */
class ProviderConnection(
    initial: ConnectionDraft,
    private val scope: CoroutineScope,
    private val fetchModels: suspend (String, String, String) -> List<String> = ProviderModels()::fetch
) {
    private val mutable = MutableStateFlow(ConnectionState(initial))
    val state = mutable.asStateFlow()
    private var revision = 0
    private var fetchJob: Job? = null

    fun edit(change: (ConnectionDraft) -> ConnectionDraft) {
        if (mutable.value.saving) return
        val old = mutable.value
        val draft = change(old.draft)
        val changed = draft.type != old.draft.type || draft.baseUrl != old.draft.baseUrl || draft.apiKey != old.draft.apiKey
        if (changed) { revision++; fetchJob?.cancel() }
        mutable.value = if (changed) ConnectionState(draft) else old.copy(draft = draft, error = null)
    }

    fun chooseTemplate(template: ConnectionTemplate) = edit {
        // Do not send a previous provider's key to a newly selected service.
        ConnectionDraft(template.label, template.type, template.baseUrl, asMain = it.asMain, asSub = template == ConnectionTemplate.DEEPSEEK || it.asSub)
    }

    fun fetch() {
        if (mutable.value.saving || mutable.value.fetching) return
        val draft = mutable.value.draft
        val ticket = ++revision
        fetchJob?.cancel()
        mutable.value = mutable.value.copy(fetching = true, verified = false, models = emptyList(), error = null)
        fetchJob = scope.launch {
            try {
                val models = fetchModels(draft.type, draft.baseUrl.trim(), draft.apiKey.trim()).distinct().filter { it.isNotBlank() }
                check(models.isNotEmpty()) { "没有返回可选模型" }
                if (ticket == revision) {
                    val current = mutable.value.draft
                    // First-time connections require an explicit choice; keep a still-valid existing choice on refresh.
                    mutable.value = mutable.value.copy(fetching = false, verified = true, models = models,
                        draft = current.copy(model = current.model.takeIf { it in models }.orEmpty()))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (ticket == revision) mutable.value = mutable.value.copy(fetching = false, error = safeError(e, draft.apiKey))
            }
        }
    }

    fun save(existing: AIProviderEntity?, onSave: suspend (AIProviderEntity) -> Unit, onSaved: () -> Unit) {
        val current = mutable.value
        if (!current.canSave) return
        mutable.value = current.copy(saving = true, error = null)
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                val draft = current.draft
                val entity = existing?.copy(name = draft.name.trim(), providerType = draft.type, apiBaseUrl = draft.baseUrl.trim().trimEnd('/'),
                    apiKeyEncrypted = draft.apiKey.trim(), defaultModel = draft.model, availableModels = Json.encodeToString(current.models),
                    isMainAI = draft.asMain, isSubAI = draft.asSub, updatedAt = now)
                    ?: AIProviderEntity(UUID.randomUUID().toString(), draft.name.trim(), draft.type, draft.baseUrl.trim().trimEnd('/'),
                        draft.apiKey.trim(), draft.model, Json.encodeToString(current.models), null, null,
                        draft.asMain, draft.asSub, true, now, now)
                onSave(entity)
                onSaved()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.value = mutable.value.copy(saving = false, error = "保存失败，请重试") }
        }
    }

    private fun safeError(error: Exception, key: String): String {
        val message = error.message ?: "连接失败，请检查地址、密钥和网络后重试"
        return (if (key.isBlank()) message else message.replace(key, "[密钥已隐藏]"))
            .replace(Regex("sk-[A-Za-z0-9_-]+"), "[密钥已隐藏]").take(180)
    }
}
