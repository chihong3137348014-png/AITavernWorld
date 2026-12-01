package com.aitavern.world.presentation.viewmodel

import androidx.compose.runtime.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.BuiltInWorldTemplates
import com.aitavern.world.data.repository.MistWorld
import com.aitavern.world.data.repository.WorldbookEditSession
import com.aitavern.world.data.repository.WorldbookEditingRepository
import com.aitavern.world.data.repository.WorkshopCreationRepository
import com.aitavern.world.domain.model.WorkshopWorldbookEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import javax.inject.Inject

/** Large source text stays in the ViewModel, never in navigation arguments or Android Bundles. */
@HiltViewModel
class WorldbookEditViewModel @Inject constructor(private val repository: WorldbookEditingRepository,
    private val templates: BuiltInWorldTemplates, savedState: SavedStateHandle,
    private val workshop: WorkshopCreationRepository) : ViewModel() {
    val readOnly = savedState.get<String>("builtin") == MistWorld.ID
    val isBook = savedState.get<String>("kind") == "book"
    private val worldId = savedState.get<String>("world").orEmpty()
    private val entryId = savedState.get<String>("entry").orEmpty()
    private val bookId = savedState.get<String>("book").orEmpty()
    var session by mutableStateOf<WorldbookEditSession?>(null); private set
    var raw by mutableStateOf<JsonObject?>(null); private set
    var bookName by mutableStateOf("")
    var loading by mutableStateOf(true); private set
    var saving by mutableStateOf(false); private set
    var generating by mutableStateOf(false); private set
    var generationError by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    val numberInputs = mutableStateMapOf<String, String>()
    val inputErrors = mutableStateMapOf<String, String>()
    private var initial: JsonObject? = null
    private var initialName = ""
    val dirty: Boolean get() = !readOnly && (raw != initial || bookName != initialName || inputErrors.isNotEmpty())
    init { load() }
    fun load() {
        viewModelScope.launch {
            loading = true; error = null
            try {
                if (readOnly) {
                    val root = Json.parseToJsonElement(templates.mist().sourceJson).jsonObject
                    raw = root["entries"]!!.jsonObject[entryId]?.jsonObject ?: error("原始条目不存在")
                } else {
                    val loaded = if (isBook) repository.loadBook(bookId) else repository.loadEntry(worldId, entryId, bookId)
                    session = loaded; raw = if (isBook) JsonObject(loaded.root - "entries") else loaded.raw
                    bookName = loaded.book?.name.orEmpty()
                }
                initial = raw; initialName = bookName; numberInputs.clear(); inputErrors.clear()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "读取失败：${e.message}" }
            finally { loading = false }
        }
    }
    fun set(key: String, value: JsonElement) {
        if (readOnly || saving || generating) return
        raw = raw?.let { JsonObject(it + (key to value)) }
    }

    fun generateEntry(idea: String, onDraft: () -> Unit) {
        if (readOnly || isBook || loading || saving || generating) return
        val current = raw ?: return
        val content = (current["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val title = (current["comment"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val keys = (current["key"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString("，")
        val draft = WorkshopWorldbookEntry(title = title, content = content, keywordText = keys,
            alwaysActive = (current["constant"] as? JsonPrimitive)?.booleanOrNull == true)
        generationError = null
        generating = true
        viewModelScope.launch {
            try {
                val entry = workshop.generateWorldbookEntry(idea, bookName,
                    draft.takeIf { title.isNotBlank() || content.isNotBlank() })
                raw = JsonObject(current + mapOf(
                    "comment" to JsonPrimitive(entry.title),
                    "content" to JsonPrimitive(entry.content),
                    "key" to JsonArray(entry.keywords.map(::JsonPrimitive)),
                    "constant" to JsonPrimitive(entry.alwaysActive),
                ))
                onDraft()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                generationError = "生成失败：${e.message ?: "请检查副 AI 连接后重试"}"
            } finally {
                generating = false
            }
        }
    }
    fun setNumber(key: String, value: String, range: IntRange, nullable: Boolean = false) {
        if (readOnly || saving) return
        numberInputs[key] = value
        val number = value.toIntOrNull()
        when {
            value.isBlank() && nullable -> { inputErrors.remove(key); set(key, JsonNull) }
            number == null || number !in range -> inputErrors[key] = "请输入 ${range.first}～${range.last} 的整数"
            else -> { inputErrors.remove(key); set(key, JsonPrimitive(number)) }
        }
    }
    fun save(onSaved: () -> Unit) {
        if (readOnly || saving || generating || inputErrors.isNotEmpty()) return
        val snapshot = session ?: return
        val source = raw ?: return
        saving = true; error = null
        viewModelScope.launch {
            try {
                if (isBook) repository.saveBook(snapshot, source, bookName) else repository.saveEntry(snapshot, source)
                initial = source; initialName = bookName; onSaved()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "保存失败：${e.message}" }
            finally { saving = false }
        }
    }
    fun delete(onDeleted: () -> Unit) {
        val snapshot = session ?: return
        if (readOnly || saving || snapshot.original == null) return
        saving = true; error = null
        viewModelScope.launch {
            try { repository.deleteEntry(snapshot); onDeleted() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "删除失败：${e.message}" }
            finally { saving = false }
        }
    }
}
