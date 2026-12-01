package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.TagRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import com.aitavern.world.data.entity.TagScope
import com.aitavern.world.data.repository.TagCatalog
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TagViewModel @Inject constructor(private val repository: TagRepository) : ViewModel() {
    val catalog = repository.catalog.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TagCatalog())
    private val labels = TagScope.entries.associateWith { scope ->
        repository.labels(scope).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }
    fun labels(scope: TagScope) = labels.getValue(scope)
    val error = MutableStateFlow<String?>(null)
    private fun run(action: suspend () -> Unit) = viewModelScope.launch {
        try { action(); error.value = null } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error.value = failure.message ?: "标签未能保存，请重试"
        }
    }
    fun create(scope: TagScope, name: String) = run { repository.create(scope, name) }
    fun rename(scope: TagScope, old: String, name: String) = run { repository.rename(scope, old, name) }
    fun delete(scope: TagScope, name: String) = run { repository.delete(scope, name) }
    fun toggle(scope: TagScope, id: String, name: String) = run { repository.toggle(scope, id, name) }
}
