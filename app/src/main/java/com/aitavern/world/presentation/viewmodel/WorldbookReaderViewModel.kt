package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.data.entity.WorldbookDocumentEntity
import com.aitavern.world.data.repository.BuiltInWorldTemplates
import com.aitavern.world.data.repository.BuiltInWorldbookInstaller
import com.aitavern.world.data.repository.CardWorldBookRepository
import com.aitavern.world.data.repository.MistWorld
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class WorldbookReadingState(val title: String = "世界书", val subtitle: String = "",
    val entries: List<WorldbookEntryEntity> = emptyList(), val loading: Boolean = true, val error: String? = null,
    val books: List<WorldbookDocumentEntity> = emptyList())

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorldbookReaderViewModel @Inject constructor(private val database: AppDatabase,
    private val templates: BuiltInWorldTemplates, private val installer: BuiltInWorldbookInstaller,
    savedState: SavedStateHandle) : ViewModel() {
    val isBuiltIn = savedState.get<String>("builtin") == MistWorld.ID
    val targetWorldId = savedState.get<String>("world").orEmpty()
    val bookId = savedState.get<String>("book").orEmpty()
    private val _state = MutableStateFlow(WorldbookReadingState())
    val state = _state.asStateFlow()
    val saving = MutableStateFlow(false)
    val feedback = MutableStateFlow<String?>(null)
    val worlds = database.worldDao().observeAll().catch {
        feedback.value = "世界列表读取失败：${it.message}"; emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private var readJob: Job? = null
    init { reload() }

    fun reload() {
        readJob?.cancel()
        _state.value = WorldbookReadingState()
        readJob = viewModelScope.launch {
            try {
                if (!isBuiltIn && targetWorldId.isNotBlank()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        CardWorldBookRepository(database).ensureWorld(targetWorldId)
                    }
                }
                if (isBuiltIn) {
                    val template = templates.mist()
                    _state.value = WorldbookReadingState("迷雾世界", "世界设定",
                        template.entries("builtin-preview").sortedBy { it.priority }, loading = false)
                } else if (bookId.isNotBlank()) {
                    database.worldbookDocumentDao().observeAll().flatMapLatest { documents ->
                        val book = documents.firstOrNull { it.id == bookId } ?: error("世界书已不存在")
                        require(targetWorldId.isBlank() || book.worldId == targetWorldId) { "世界书不属于当前世界" }
                        val ids = Json.decodeFromString<List<String>>(book.entryIds).toSet()
                        val rootId = book.sourceBookId ?: book.id
                        val count = documents.count { (it.id == rootId || it.sourceBookId == rootId) && it.worldId.isNotBlank() && database.worldDao().getById(it.worldId) != null }
                        database.worldbookEntryDao().observeByWorld(book.worldId).map { rows ->
                            val subtitle = if (CardWorldBookRepository.isCardBook(book.id)) "随卡世界书 · 修改保存在当前世界"
                                else "用于 $count 个世界 · 修改会同步到关联世界"
                            WorldbookReadingState(book.name, subtitle,
                                rows.filter { it.id in ids }.sortedBy { it.priority }, loading = false, books = listOf(book))
                        }
                    }.collect { _state.value = it }
                } else {
                    require(targetWorldId.isNotBlank()) { "缺少世界归属，请从资料库或世界档案重新打开" }
                    combine(database.worldDao().observeById(targetWorldId), database.worldbookEntryDao().observeByWorld(targetWorldId),
                        database.worldbookDocumentDao().observeAll()) { world, allEntries, documents ->
                        require(world != null) { "这个世界已不存在" }
                        val worldBooks = documents.filter { it.worldId == targetWorldId }
                        worldBooks.forEach { Json.decodeFromString<List<String>>(it.entryIds) }
                        val book = if (bookId.isBlank()) null else documents.firstOrNull { it.id == bookId && it.worldId == targetWorldId }
                        require(bookId.isBlank() || book != null) { "这份世界书已不存在或不属于当前世界" }
                        val ids = book?.let { Json.decodeFromString<List<String>>(it.entryIds).toSet() }
                        WorldbookReadingState(book?.name ?: "${world.name}的世界书", "绑定：${world.name} · 以下为实际保存的条目",
                            allEntries.filter { ids == null || it.id in ids }.sortedBy { it.priority }, loading = false,
                            books = if (book == null) worldBooks else listOf(book))
                    }.collect { _state.value = it }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _state.value = WorldbookReadingState(loading = false, error = "读取世界书失败：${e.message}") }
        }
    }

    fun attachToWorld(worldId: String, onAttached: (String, String) -> Unit) {
        if (!isBuiltIn || saving.value) return
        saving.value = true
        viewModelScope.launch {
            try {
                val result = installer.attachMist(worldId)
                feedback.value = if (result.created) "已加入世界，共 ${result.entryCount} 条" else "已加入过这份世界书，现有内容已保留"
                onAttached(result.bookId, worldId)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { feedback.value = "添加失败：${e.message}" }
            finally { saving.value = false }
        }
    }
}
