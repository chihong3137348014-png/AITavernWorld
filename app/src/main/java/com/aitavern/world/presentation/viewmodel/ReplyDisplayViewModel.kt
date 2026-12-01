package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.ReplyDisplayRepository
import com.aitavern.world.domain.model.ReplyDisplaySettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReplyDisplayViewModel @Inject constructor(private val repository: ReplyDisplayRepository) : ViewModel() {
    val settings = repository.settings
    val loadError = repository.error
    fun save(value: ReplyDisplaySettings, done: (String?) -> Unit) = viewModelScope.launch {
        val error = kotlinx.coroutines.withContext(Dispatchers.IO) {
            try { repository.save(value); null } catch (e: Exception) { e.message ?: "隐藏规则保存失败" }
        }
        done(error)
    }
}
