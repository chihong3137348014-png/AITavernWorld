package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.PersonGenerationRepository
import com.aitavern.world.data.repository.WorkshopCreationRepository
import com.aitavern.world.domain.model.PersonGenerationSettings
import com.aitavern.world.domain.model.WorkshopDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class WorkshopCreationViewModel @Inject constructor(private val repository: WorkshopCreationRepository,
    private val personGeneration: PersonGenerationRepository, savedState: SavedStateHandle) : ViewModel() {
    private val kind = savedState.get<String>("kind").orEmpty()
    private val isWorldbook = kind == WorkshopDraft.WORLDBOOK
    val draft = MutableStateFlow(WorkshopDraft(kind = kind))
    val loading = MutableStateFlow(true); val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null); val feedback = MutableStateFlow("")
    val worldbooks = repository.availableWorldbooks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val personGenerationSettings = personGeneration.settings
    val personGenerationLoadError = personGeneration.loadError
    private var task: Job? = null
    private var draftWrite: Job? = null
    init { viewModelScope.launch {
        try { repository.restore(kind)?.let { draft.value = it } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "恢复草稿失败：${e.message}" }
        finally { loading.value = false }
    } }

    fun change(update: (WorkshopDraft) -> WorkshopDraft) {
        if (busy.value || loading.value || draft.value.savedId != null) return
        val updated = update(draft.value)
        if (updated == draft.value) return
        draft.value = updated
        draftWrite?.cancel()
        draftWrite = viewModelScope.launch {
            delay(350)
            try { repository.store(updated) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "草稿暂未保存：${e.message}" }
        }
    }
    fun improve(fieldIds: Set<String> = emptySet()) {
        if (busy.value || loading.value || draft.value.savedId != null) return
        busy.value = true; error.value = null
        task = viewModelScope.launch {
            try {
                draftWrite?.join()
                val result = if (kind == "CHARACTER") {
                    val fields = personGenerationSettings.value.availableWorkshopFields.filter { it.id in fieldIds }
                    require(fields.size == fieldIds.size) { "选中的条目已变更，请重新选择" }
                    repository.improveCharacter(draft.value, feedback.value, fields)
                } else if (isWorldbook) {
                    val current = draft.value
                    repository.store(current)
                    repository.improve(current, current.worldbookFeedback)
                } else repository.improve(draft.value, feedback.value)
                if (isWorldbook) {
                    ensureActive()
                    withContext(NonCancellable) {
                        repository.store(result)
                        draft.value = result
                    }
                } else {
                    repository.store(result)
                    draft.value = result
                }
                feedback.value = ""
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "完善失败：${e.message}。现有草稿已保留。" }
            finally { busy.value = false }
        }
    }
    fun updatePersonGeneration(change: (PersonGenerationSettings) -> PersonGenerationSettings, onDone: (String?) -> Unit) =
        viewModelScope.launch {
            try {
                personGeneration.update(change)
                onDone(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onDone(e.message ?: "人物生成设置保存失败")
            }
        }
    fun cancel() { task?.cancel() }

    fun leave(onBack: () -> Unit) {
        if (!isWorldbook || draft.value.savedId != null || !draft.value.hasContent) {
            onBack()
            return
        }
        if (loading.value) return
        loading.value = true
        viewModelScope.launch {
            try {
                task?.cancelAndJoin()
                draftWrite?.cancelAndJoin()
                repository.store(draft.value)
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = "草稿暂未保存：${e.message}"
            } finally {
                loading.value = false
            }
        }
    }
    fun clearDraft() {
        if (busy.value || loading.value) return
        loading.value = true
        error.value = null
        viewModelScope.launch {
            try {
                draftWrite?.cancelAndJoin()
                repository.discard(kind)
                draft.value = WorkshopDraft(kind = kind)
                feedback.value = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = "删除草稿失败：${e.message}"
            } finally {
                loading.value = false
            }
        }
    }
    fun save() {
        if (busy.value || loading.value || draft.value.savedId != null) return
        busy.value = true; error.value = null
        task = viewModelScope.launch {
            try {
                draftWrite?.join()
                if (isWorldbook) {
                    repository.store(draft.value)
                    ensureActive()
                    withContext(NonCancellable) { saveCurrentDraft() }
                } else saveCurrentDraft()
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "保存失败：${e.message}" }
            finally { busy.value = false }
        }
    }

    private suspend fun saveCurrentDraft() {
        val id = repository.save(draft.value)
        draft.value = draft.value.copy(savedId = id)
        repository.store(draft.value)
    }
}
