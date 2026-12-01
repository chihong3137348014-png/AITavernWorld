package com.aitavern.world.presentation.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.DiagnosticRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(private val repository: DiagnosticRepository, @ApplicationContext private val context: Context) : ViewModel() {
    val events = repository.events
    val storageError = repository.storageError
    val loading = MutableStateFlow(true)
    val busy = MutableStateFlow(false)
    val status = MutableStateFlow<String?>(null)
    init { viewModelScope.launch { try { repository.load() } finally { loading.value = false } } }
    fun clear() = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        try { repository.clear(); if (storageError.value == null) status.value = "错误日志已清空" }
        finally { busy.value = false }
    }
    fun export(uri: Uri) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        try {
            val text = repository.exportJson()
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("无法写入所选位置")
            }
            status.value = "错误日志已导出"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status.value = "导出未完成，请检查所选位置后重试。" }
        finally { busy.value = false }
    }
}
