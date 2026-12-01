package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.repository.WorldbookLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WorldbookBindingsViewModel @Inject constructor(db: AppDatabase, private val books: WorldbookLibraryRepository,
    savedState: SavedStateHandle) : ViewModel() {
    private val id = savedState.get<String>("book").orEmpty()
    val worlds = db.worldDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val name = MutableStateFlow("世界书")
    val loading = MutableStateFlow(true)
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    init { viewModelScope.launch {
        try { name.value = books.source(id).name; selected.value = books.bindings(id) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "读取失败：${e.message}" }
        finally { loading.value = false }
    } }
    fun toggle(world: String) { if (!loading.value && !saving.value) selected.value = if (world in selected.value) selected.value - world else selected.value + world }
    fun save(onSaved: () -> Unit) = viewModelScope.launch {
        if (loading.value || saving.value) return@launch
        saving.value = true; error.value = null
        try { books.setWorlds(id, selected.value); onSaved() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "保存失败：${e.message}" }
        finally { saving.value = false }
    }
}
