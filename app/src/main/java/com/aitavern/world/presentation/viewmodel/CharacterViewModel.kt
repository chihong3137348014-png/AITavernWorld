package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.dao.CharacterDao
import com.aitavern.world.data.repository.CharacterRepository
import com.aitavern.world.data.dao.WorldCharacterDao
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.GalleryImageEntity
import com.aitavern.world.data.repository.GalleryRepository
import com.aitavern.world.domain.engine.worldstate.WorldStateEngine
import com.aitavern.world.domain.model.ActionSource
import com.aitavern.world.domain.model.ActionType
import com.aitavern.world.domain.model.WorldAction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class CharacterViewModel @Inject constructor(
    private val characterDao: CharacterDao,
    private val charactersRepository: CharacterRepository,
    private val worldCharacterDao: WorldCharacterDao,
    private val worldStateEngine: WorldStateEngine,
    private val covers: com.aitavern.world.data.repository.WorldCoverRepository,
    val gallery: GalleryRepository,
    private val workshop: com.aitavern.world.data.repository.WorkshopCreationRepository? = null
) : ViewModel() {

    private val _characters = MutableStateFlow<List<CharacterEntity>>(emptyList())
    val characters: StateFlow<List<CharacterEntity>> = _characters.asStateFlow()

    private val _worldCharacters = MutableStateFlow<List<com.aitavern.world.data.entity.WorldCharacterEntity>>(emptyList())
    val worldCharacters: StateFlow<List<com.aitavern.world.data.entity.WorldCharacterEntity>> = _worldCharacters.asStateFlow()

    private val _currentCharacter = MutableStateFlow<CharacterEntity?>(null)
    val currentCharacter: StateFlow<CharacterEntity?> = _currentCharacter.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val refining = MutableStateFlow(false)
    val editError = MutableStateFlow<String?>(null)
    val savingCover = MutableStateFlow(false)
    val coverFeedback = MutableStateFlow<String?>(null)
    val galleryBusy = MutableStateFlow(false)
    val galleryFeedback = MutableStateFlow<String?>(null)

    fun bindGallery(id: String, imageIds: Set<String>, categoryIds: Set<String>, onBound: () -> Unit) = galleryOperation {
        check(characterDao.getById(id) != null) { "人物已不存在" }
        val first = gallery.bindCharacter(id, imageIds, categoryIds)
        galleryFeedback.value = "已绑定到人物图库"
        if (first != null && !savingCover.value && characterDao.getById(id)?.avatarPath.isNullOrBlank()) {
            savingCover.value = true
            try {
                saveGalleryCover(id, first)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                coverFeedback.value = "图片已绑定，封面设置失败：${error.message ?: "无法读取图片"}"
            } finally { savingCover.value = false }
        }
        onBound()
    }

    fun unbindGalleryImage(id: String, imageId: String) = galleryOperation {
        gallery.unbindCharacterImage(id, imageId)
        galleryFeedback.value = "已解除图片绑定"
    }

    fun unbindGalleryCategory(id: String, categoryId: String) = galleryOperation {
        gallery.unbindCharacterCategory(id, categoryId)
        galleryFeedback.value = "已解除子分类绑定"
    }

    fun setGalleryCover(id: String, image: GalleryImageEntity, onSaved: () -> Unit = {}) = viewModelScope.launch {
        if (savingCover.value || _isLoading.value) return@launch
        savingCover.value = true
        try {
            saveGalleryCover(id, image)
            onSaved()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            coverFeedback.value = error.message ?: "封面修改失败"
        } finally { savingCover.value = false }
    }

    private fun galleryOperation(action: suspend () -> Unit) = viewModelScope.launch {
        if (galleryBusy.value || _isLoading.value) return@launch
        galleryBusy.value = true
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            galleryFeedback.value = error.message ?: "图库操作失败"
        } finally { galleryBusy.value = false }
    }

    private suspend fun saveGalleryCover(id: String, image: GalleryImageEntity) {
        covers.setCharacterGalleryCover(id, { gallery.storage.open(image) }) { characterDao.replaceAvatar(id, it) }
        if (_currentCharacter.value?.id == id) _currentCharacter.value = characterDao.getById(id)
        coverFeedback.value = "人物封面已更新"
    }

    fun setCover(id: String, uri: android.net.Uri?) = viewModelScope.launch {
        if (savingCover.value || _isLoading.value) return@launch
        savingCover.value = true
        try {
            if (uri == null) covers.removeCharacterCover(id) { characterDao.replaceAvatar(id, null) }
            else covers.setCharacterCover(id, uri) { characterDao.replaceAvatar(id, it) }
            if (_currentCharacter.value?.id == id) _currentCharacter.value = characterDao.getById(id)
            coverFeedback.value = if (uri == null) "已恢复默认封面" else "封面已保存在本机"
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            coverFeedback.value = error.message ?: "封面修改失败"
        } finally { savingCover.value = false }
    }
    private var refinement: kotlinx.coroutines.Job? = null
    fun cancelRefinement() { refinement?.cancel(); refining.value = false }
    fun refineCharacter(base: CharacterEntity, feedback: String, onDraft: (CharacterEntity) -> Unit) {
        if (refining.value || feedback.isBlank()) return
        refining.value = true; editError.value = null
        refinement = viewModelScope.launch {
            try {
                val repo = workshop ?: error("副 AI 创作连接不可用")
                val draft = com.aitavern.world.domain.model.WorkshopDraft(kind = "CHARACTER", idea = "按补充要求修改这位既有人物，保持其身份与未要求修改的设定。",
                    name = base.name, description = com.aitavern.world.domain.model.CharacterProfile.plainDescription(base),
                    rules = base.systemPrompt.orEmpty(), opening = base.firstMessage, personality = base.personality,
                    scenario = base.scenario, profile = com.aitavern.world.domain.model.CharacterProfile.read(base))
                val improved = repo.improve(draft, feedback, preserveExisting = true)
                onDraft(com.aitavern.world.domain.model.CharacterProfile.apply(base.copy(name = improved.name, description = improved.description,
                    personality = improved.personality, scenario = improved.scenario, firstMessage = improved.opening,
                    systemPrompt = improved.rules.takeIf { it.isNotBlank() }), improved.profile))
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                editError.value = error.message ?: "AI 修改失败，原人物已保留"
            } finally { refining.value = false }
        }
    }

    private val _importStatus = MutableStateFlow<ImportStatus?>(null)
    val importStatus: StateFlow<ImportStatus?> = _importStatus.asStateFlow()

    sealed class ImportStatus {
        data class Failure(val message: String) : ImportStatus()
    }

    init {
        loadCharacters()
    }

    fun loadCharacters() {
        viewModelScope.launch {
            characterDao.observeAll().collect { charList ->
                _characters.value = charList
            }
        }
    }

    fun loadWorldCharacters(worldId: String) {
        viewModelScope.launch {
            worldCharacterDao.observeByWorld(worldId).collect { wcList ->
                _worldCharacters.value = wcList
            }
        }
    }

    fun loadCharacter(characterId: String) {
        viewModelScope.launch {
            _currentCharacter.value = characterDao.getById(characterId)
        }
    }

    fun deleteCharacter(id: String, onDeleted: () -> Unit) {
        if (_isLoading.value || refining.value || savingCover.value || galleryBusy.value) return
        _isLoading.value = true
        editError.value = null
        viewModelScope.launch {
            try {
                covers.removeCharacterCover(id) {
                    val previous = characterDao.getById(id)?.avatarPath
                    charactersRepository.deleteCharacter(id)
                    previous
                }
                _currentCharacter.value = null
                onDeleted()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                editError.value = "删除人物失败：${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun addToWorld(worldId: String, characterId: String) {
        viewModelScope.launch {
            if (worldCharacterDao.getInstance(worldId, characterId)?.isActive == true) return@launch
            val action = WorldAction(
                id = UUID.randomUUID().toString(),
                worldId = worldId,
                actionType = ActionType.CHARACTER_ADD_TO_WORLD,
                source = ActionSource.USER,
                payload = mapOf("character_id" to JsonPrimitive(characterId)),
                timestamp = System.currentTimeMillis(),
                description = "Add character to world"
            )
            val result = worldStateEngine.executeAction(action)
            if (!result.success) _importStatus.value = ImportStatus.Failure(result.error ?: "角色加入失败")
        }
    }

    fun removeFromWorld(worldId: String, characterId: String) {
        viewModelScope.launch {
            val action = WorldAction(
                id = UUID.randomUUID().toString(),
                worldId = worldId,
                actionType = ActionType.CHARACTER_REMOVE_FROM_WORLD,
                source = ActionSource.USER,
                payload = mapOf("character_id" to JsonPrimitive(characterId)),
                timestamp = System.currentTimeMillis(),
                description = "Remove character from world"
            )
            val result = worldStateEngine.executeAction(action)
            if (!result.success) _importStatus.value = ImportStatus.Failure(result.error ?: "人物退出失败")
        }
    }

    fun setCharacterBookEnabled(worldId: String, characterId: String, enabled: Boolean) {
        viewModelScope.launch {
            try {
                val instance = worldCharacterDao.getInstance(worldId, characterId) ?: return@launch
                val updated = STCharacterBookConverter.withEnabled(instance.instanceData, enabled)
                val result = worldStateEngine.executeAction(WorldAction(UUID.randomUUID().toString(), worldId,
                    ActionType.CHARACTER_UPDATE, ActionSource.USER, mapOf(
                        "character_id" to JsonPrimitive(instance.id), "is_world_instance" to JsonPrimitive(true),
                        "instance_data" to JsonPrimitive(updated)), System.currentTimeMillis(), "切换随卡世界书"))
                if (!result.success) _importStatus.value = ImportStatus.Failure(result.error ?: "设定切换失败")
            } catch (e: Exception) { _importStatus.value = ImportStatus.Failure(e.message ?: "设定切换失败") }
        }
    }

    fun updateCharacter(character: CharacterEntity, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                require(character.name.isNotBlank()) { "请填写人物名称" }
                val current = requireNotNull(characterDao.getById(character.id)) { "人物已不存在" }
                val saved = character.copy(avatarPath = current.avatarPath, updatedAt = System.currentTimeMillis())
                characterDao.update(saved)
                _currentCharacter.value = saved
                editError.value = null
                onSaved()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                editError.value = error.message ?: "保存失败，修改草稿已保留"
            }
        }
    }
}
