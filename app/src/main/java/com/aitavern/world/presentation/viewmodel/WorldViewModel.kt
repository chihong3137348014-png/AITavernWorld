package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.dao.ChatBranchDao
import com.aitavern.world.data.dao.WorldCharacterDao
import com.aitavern.world.data.dao.WorldDao
import com.aitavern.world.data.entity.ChatBranchEntity
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.data.repository.CardOpening
import com.aitavern.world.data.repository.CardWorldRepository
import com.aitavern.world.data.repository.PersonGenerationRepository
import com.aitavern.world.data.repository.WorkshopCreationRepository
import com.aitavern.world.data.repository.WorldRepository
import com.aitavern.world.domain.engine.version.VersionEngine
import com.aitavern.world.domain.engine.worldstate.WorldStateEngine
import com.aitavern.world.domain.model.PersonGenerationSettings
import com.aitavern.world.domain.model.StoryUpdate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class WorldViewModel @Inject constructor(
    private val worldDao: WorldDao,
    private val worldCharacterDao: WorldCharacterDao,
    private val chatBranchDao: ChatBranchDao,
    private val worldStateEngine: WorldStateEngine,
    private val versionEngine: VersionEngine,
    private val storyRepository: com.aitavern.world.data.repository.StoryMemoryRepository,
    private val coverRepository: com.aitavern.world.data.repository.WorldCoverRepository,
    private val workshop: WorkshopCreationRepository,
    private val personGeneration: PersonGenerationRepository,
    private val worldRepository: WorldRepository,
    private val cardWorlds: CardWorldRepository? = null,
) : ViewModel() {

    private val _worlds = MutableStateFlow<List<WorldEntity>>(emptyList())
    val worlds: StateFlow<List<WorldEntity>> = _worlds.asStateFlow()

    private val _currentWorld = MutableStateFlow<WorldEntity?>(null)
    val currentWorld: StateFlow<WorldEntity?> = _currentWorld.asStateFlow()

    private val _activeBranch = MutableStateFlow<ChatBranchEntity?>(null)
    val activeBranch: StateFlow<ChatBranchEntity?> = _activeBranch.asStateFlow()

    private val _branches = MutableStateFlow<List<ChatBranchEntity>>(emptyList())
    val branches: StateFlow<List<ChatBranchEntity>> = _branches.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val storySnapshot = MutableStateFlow(com.aitavern.world.domain.model.StorySnapshot())
    val archiveBusy = MutableStateFlow(false)
    val archiveError = MutableStateFlow<String?>(null)
    val personGenerationSettings = personGeneration.settings
    val personGenerationLoadError = personGeneration.loadError
    val error = MutableStateFlow<String?>(null)
    val savingWorld = MutableStateFlow(false)
    val worldCovers = coverRepository.covers
    val worldBackgroundOpacities = coverRepository.backgroundOpacities
    val savingCover = MutableStateFlow(false)
    val coverFeedback = MutableStateFlow<String?>(null)

    suspend fun openingPreviews(world: WorldEntity): List<CardOpening> {
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                cardWorlds?.openingsForWorld(world) ?: CardWorldRepository.nativeOpenings(world)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error.value = "开场白读取失败"
            emptyList()
        }
    }

    fun setWorldBackgroundOpacity(worldId: String, opacity: Float) = viewModelScope.launch {
        try { coverRepository.setBackgroundOpacity(worldId, opacity) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error.value = e.message ?: "封面透明度保存失败" }
    }

    fun saveStoryEdit(worldId: String, branchId: String, update: StoryUpdate, onSaved: () -> Unit) =
        editArchive(worldId, branchId, "保存档案失败") {
            storyRepository.saveEdit(worldId, branchId, update)
            if (activeBranch.value?.id == branchId) onSaved()
        }

    fun generateStoryPerson(worldId: String, branchId: String, fieldIds: Set<String>, onDraft: (StoryUpdate) -> Unit) =
        editArchive(worldId, branchId, "生成人物失败") { world ->
            val selected = personGenerationSettings.value.availableFields.filter { it.id in fieldIds }
            require(selected.size == fieldIds.size) { "选中的条目已变更，请重新选择" }
            val person = workshop.createStoryPerson(world, storyRepository.load(worldId, branchId), selected)
            if (activeBranch.value?.id == branchId) onDraft(StoryUpdate(npcs = listOf(person)))
        }

    fun updatePersonGeneration(change: (PersonGenerationSettings) -> PersonGenerationSettings, onDone: (String?) -> Unit) =
        viewModelScope.launch {
            try {
                personGeneration.update(change)
                onDone(null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onDone(e.message ?: "人物生成设置保存失败")
            }
        }

    fun generateStoryCalendar(worldId: String, branchId: String, onDraft: (StoryUpdate) -> Unit) =
        editArchive(worldId, branchId, "生成日历失败") { world ->
            val calendar = workshop.createCalendar(world, storySnapshot.value)
            if (activeBranch.value?.id == branchId) onDraft(StoryUpdate(calendar = calendar))
        }

    private fun editArchive(worldId: String, branchId: String, failure: String, action: suspend (WorldEntity) -> Unit) =
        viewModelScope.launch {
            if (archiveBusy.value) return@launch
            archiveBusy.value = true
            archiveError.value = null
            try {
                require(activeBranch.value?.id == branchId && activeBranch.value?.worldId == worldId) { "当前分支已切换，请重新打开档案" }
                action(worldDao.getById(worldId) ?: error("这个世界已不存在"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                archiveError.value = "$failure：${e.message}"
            } finally {
                archiveBusy.value = false
            }
        }
    fun setWorldCover(worldId: String, uri: android.net.Uri) = viewModelScope.launch {
        if (savingCover.value) return@launch
        savingCover.value = true
        try {
            check(worldDao.getById(worldId) != null) { "这个世界已不存在" }
            coverRepository.setCover(worldId, uri)
            if (worldDao.getById(worldId) == null) coverRepository.removeCover(worldId)
            else coverFeedback.value = "封面已保存在本机"
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error.value = "设置封面失败：${e.message}"
        } finally { savingCover.value = false }
    }
    fun removeWorldCover(worldId: String) = viewModelScope.launch {
        if (savingCover.value) return@launch
        savingCover.value = true
        try { coverRepository.removeCover(worldId); coverFeedback.value = "已恢复默认封面" }
        catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error.value = "移除封面失败：${e.message}"
        } finally { savingCover.value = false }
    }
    private var storyObservation: kotlinx.coroutines.Job? = null
    fun switchBranch(worldId: String, branchId: String) = viewModelScope.launch {
        try { versionEngine.switchBranch(worldId, branchId); loadBranches(worldId) }
        catch (e: Exception) { error.value = "切换分支失败：${e.message}" }
    }

    fun renameBranch(worldId: String, branchId: String, name: String) = viewModelScope.launch {
        try {
            versionEngine.renameBranch(worldId, branchId, name)
            if (_currentWorld.value?.id == worldId) {
                _branches.value = versionEngine.getBranches(worldId)
                _activeBranch.value = versionEngine.getActiveBranch(worldId)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = "重命名分支失败：${e.message}"
        }
    }

    init {
        loadWorlds()
    }

    fun loadWorlds() {
        viewModelScope.launch {
            _isLoading.value = true
            worldDao.observeAll().collect { worldList ->
                _worlds.value = worldList
                _isLoading.value = false
            }
        }
    }

    fun createWorld(name: String, description: String, rules: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            if (savingWorld.value) return@launch
            savingWorld.value = true
            try {
            require(name.isNotBlank()) { "请填写世界名称" }
            val now = System.currentTimeMillis()
            val worldId = UUID.randomUUID().toString()
            val world = WorldEntity(
                id = worldId,
                name = name,
                description = description,
                rules = rules,
                createdAt = now,
                updatedAt = now,
                isActive = true,
                lastAccessedAt = now
            )
            worldDao.insert(world)

            // Create the main chat branch via VersionEngine
            versionEngine.createMainBranch(worldId)
            onSaved()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error.value = "创建世界失败：${e.message}"
            } finally { savingWorld.value = false }
        }
    }

    fun editWorldSettings(worldId: String, name: String, description: String, rules: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            if (savingWorld.value) return@launch
            savingWorld.value = true
            try {
                require(name.isNotBlank()) { "请填写世界名称" }
                val old = worldDao.getById(worldId) ?: error("这个世界已不存在")
                val updated = old.copy(name = name.trim(), description = description.trim(), rules = rules.trim(), updatedAt = System.currentTimeMillis())
                worldDao.update(updated)
                if (_currentWorld.value?.id == worldId) _currentWorld.value = updated
                onSaved()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error.value = "保存世界设定失败：${e.message}"
            } finally { savingWorld.value = false }
        }
    }

    fun deleteWorld(id: String) {
        viewModelScope.launch {
            try {
                if (!worldRepository.deleteWorld(id)) return@launch
                try { coverRepository.removeCover(id) }
                catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    error.value = "世界已删除，但封面清理失败：${e.message}"
                }
                if (_currentWorld.value?.id == id) {
                    _currentWorld.value = null
                    _activeBranch.value = null
                    _branches.value = emptyList()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = "删除世界失败：${e.message}"
            }
        }
    }

    fun selectWorld(id: String) {
        viewModelScope.launch {
            coverRepository.refresh()
            val world = worldDao.getById(id)
            _currentWorld.value = world
            if (world != null) {
                worldDao.touchLastAccessed(id, System.currentTimeMillis())
                loadBranches(id)
            }
        }
    }

    private fun loadBranches(worldId: String) {
        viewModelScope.launch {
            val branchList = versionEngine.getBranches(worldId)
            _branches.value = branchList
            _activeBranch.value = versionEngine.getActiveBranch(worldId)
            storyObservation?.cancel()
            storySnapshot.value = com.aitavern.world.domain.model.StorySnapshot()
            _activeBranch.value?.let { branch -> storyObservation = viewModelScope.launch {
                try { storyRepository.observe(worldId, branch.id).collect { storySnapshot.value = it } }
                catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; error.value = "读取剧情记忆失败：${e.message}" }
            } }
        }
    }

    fun getActiveBranchForWorld(worldId: String, callback: (ChatBranchEntity?) -> Unit) {
        viewModelScope.launch {
            val branch = versionEngine.getActiveBranch(worldId)
            callback(branch)
        }
    }
}
