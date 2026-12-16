package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.repository.PeoplePanelRepository
import com.aitavern.world.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
class PeoplePanelViewModel @Inject constructor(private val repository: PeoplePanelRepository, private val db: AppDatabase,
    handle: SavedStateHandle) : ViewModel() {
    val worldId = handle.get<String>("worldId").orEmpty()
    val personId = handle.get<String>("person").orEmpty()
    val mode = handle.get<String>("mode").orEmpty()
    private val requestedBranch = handle.get<String>("branch").orEmpty()
    val state = MutableStateFlow(PeoplePanelState())
    val story = MutableStateFlow(StorySnapshot())
    val fields = MutableStateFlow<Map<String, String>>(emptyMap())
    val locks = MutableStateFlow<Set<String>>(emptySet())
    val loading = MutableStateFlow(true)
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val feedback = MutableStateFlow<String?>(null)
    val dirty = MutableStateFlow(false)
    private var editSettings = ""
    private var observation: Job? = null
    init { load() }
    fun load() {
        observation?.cancel()
        observation = viewModelScope.launch {
            loading.value = true; error.value = null
            try {
                var refreshRequested = false
                val branch = if (requestedBranch.isBlank()) db.chatBranchDao().getActive(worldId)
                    else db.chatBranchDao().getById(requestedBranch)
                require(branch?.worldId == worldId) { "请先进入这个世界的故事" }
                val branchId = branch!!.id
                story.value = StorySnapshot()
                if (personId.isNotBlank() && mode != "edit") launch {
                    com.aitavern.world.data.repository.InventoryRepository(db).observe(worldId, branchId).collect { inventory ->
                        story.value = if (inventory.readError == null && inventory.branchId == branchId)
                            inventory.gameplay.story else StorySnapshot()
                    }
                }
                repository.observe(worldId, branchId).collect { snapshot ->
                    state.value = snapshot; loading.value = false
                    if (mode == "edit" && editSettings.isBlank()) snapshot.people[personId]?.let {
                        fields.value = it.fields; locks.value = it.locked; editSettings = snapshot.settingsHash
                    }
                    if (!refreshRequested && snapshot.enabled && mode != "edit") {
                        refreshRequested = true
                        if (snapshot.status != "已更新") repository.schedule(worldId, branch.id)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "人物资料读取失败：${e.message}"; loading.value = false }
        }
    }
    fun refresh() { if (state.value.enabled && state.value.branchId.isNotBlank()) repository.schedule(worldId, state.value.branchId) }
    fun edit(key: String, value: String) { fields.value = fields.value + (key to value); dirty.value = true }
    fun lock(key: String, enabled: Boolean) { locks.value = if (enabled) locks.value + key else locks.value - key; dirty.value = true }
    fun addField(key: String): Boolean {
        val name = key.trim()
        if (name.isEmpty() || name.length > 60 || name in fields.value || fields.value.size >= 40) return false
        edit(name, ""); return true
    }
    fun save(onSaved: () -> Unit) {
        if (saving.value) return
        saving.value = true; error.value = null
        val snapshot = fields.value; val locked = locks.value
        viewModelScope.launch {
            try {
                repository.save(worldId, state.value.branchId, personId, editSettings, snapshot, locked)
                dirty.value = false; onSaved()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = e.message ?: "保存失败，修改仍保留" }
            finally { saving.value = false }
        }
    }
}
