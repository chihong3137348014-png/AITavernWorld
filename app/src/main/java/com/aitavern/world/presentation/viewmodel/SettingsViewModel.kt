package com.aitavern.world.presentation.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.dao.AIProviderDao
import com.aitavern.world.data.entity.AIProviderEntity
import com.aitavern.world.data.importexport.backup.BackupEngine
import com.aitavern.world.data.importexport.backup.BackupResult
import com.aitavern.world.data.importexport.backup.RestoreResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val app: Application,
    private val aiProviderDao: AIProviderDao,
    private val backupEngine: BackupEngine,
    private val conversationRepository: com.aitavern.world.data.repository.ConversationSettingsRepository
) : ViewModel() {
    val conversationSettings = conversationRepository.global
    fun saveConversationSettings(settings: com.aitavern.world.domain.model.ConversationSettings) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        try { conversationRepository.save(settings); _backupStatus.value = "全局人设已保存；未单独设置的聊天会跟随此人设" }
        catch (e: Exception) { _backupStatus.value = "保存失败：${e.message}" }
    }

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()
    val backupBusy = MutableStateFlow(false)

    private val _providers = MutableStateFlow<List<AIProviderEntity>>(emptyList())
    val providers: StateFlow<List<AIProviderEntity>> = _providers.asStateFlow()


    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        loadProviders()
        loadPresets()
    }

    private fun loadProviders() {
        viewModelScope.launch {
            aiProviderDao.observeAll().collect { providerList ->
                _providers.value = providerList
            }
        }
    }

    private fun loadPresets() {
    }

    fun addProvider(
        name: String,
        providerType: String,
        apiBaseUrl: String,
        apiKey: String,
        model: String?,
        asMain: Boolean = false,
        asSub: Boolean = false
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val provider = AIProviderEntity(
                id = UUID.randomUUID().toString(),
                name = name,
                providerType = providerType,
                apiBaseUrl = apiBaseUrl,
                apiKeyEncrypted = apiKey,
                defaultModel = model,
                availableModels = null,
                customHeaders = null,
                extraParams = null,
                isMainAI = asMain,
                isSubAI = asSub,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            )
            if (asMain) aiProviderDao.getMainAI()?.let { aiProviderDao.update(it.copy(isMainAI = false)) }
            if (asSub) aiProviderDao.getSubAI()?.let { aiProviderDao.update(it.copy(isSubAI = false)) }
            aiProviderDao.insert(provider)
        }
    }

    fun updateProvider(provider: AIProviderEntity) {
        viewModelScope.launch {
            aiProviderDao.update(provider.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun saveConnection(provider: AIProviderEntity) {
        aiProviderDao.saveConnection(provider)
        _backupStatus.value = "连接已保存：${provider.defaultModel}"
    }
    fun useForBoth(provider: AIProviderEntity) = viewModelScope.launch {
        try {
            aiProviderDao.saveConnection(provider.copy(isMainAI = true, isSubAI = true, updatedAt = System.currentTimeMillis()))
            _backupStatus.value = "主 AI 和共用副 AI 均已设为「${provider.name}」"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { _backupStatus.value = "共用连接保存失败，请重试" }
    }

    fun deleteProvider(provider: AIProviderEntity) {
        viewModelScope.launch {
            aiProviderDao.delete(provider)
        }
    }

    fun setMainAI(providerId: String) {
        viewModelScope.launch {
            // Clear previous main AI
            val current = aiProviderDao.getMainAI()
            if (current != null) {
                aiProviderDao.update(current.copy(isMainAI = false, updatedAt = System.currentTimeMillis()))
            }
            // Set new main AI
            val provider = aiProviderDao.getById(providerId)
            if (provider != null) {
                aiProviderDao.update(provider.copy(isMainAI = true, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun setSubAI(providerId: String) {
        viewModelScope.launch {
            // Clear previous sub AI
            val current = aiProviderDao.getSubAI()
            if (current != null) {
                aiProviderDao.update(current.copy(isSubAI = false, updatedAt = System.currentTimeMillis()))
            }
            // Set new sub AI
            val provider = aiProviderDao.getById(providerId)
            if (provider != null) {
                aiProviderDao.update(provider.copy(isSubAI = true, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun exportBackup(uri: Uri, includeGalleryMedia: Boolean, world: String? = null) = backupTask { temp ->
        val result = if (world == null) backupEngine.backupFullApp(temp, includeGalleryMedia)
            else backupEngine.backupWorld(world, temp, includeGalleryMedia)
        when (result) {
            is BackupResult.Success -> {
                val destination = requireNotNull(app.contentResolver.openOutputStream(uri, "wt")) { "无法打开备份位置" }
                destination.use { output -> temp.inputStream().use { it.copyTo(output) } }
                "备份已保存（${result.sizeBytes / 1024} KB）"
            }
            is BackupResult.Error -> "备份失败：${result.message}"
        }
    }

    fun importBackup(uri: Uri) = backupTask { temp ->
        val source = requireNotNull(app.contentResolver.openInputStream(uri)) { "无法读取备份文件" }
        source.use { input -> temp.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                require(size <= 1024L * 1024 * 1024) { "备份文件超过 1 GB" }
                output.write(buffer, 0, count)
            }
        } }
        when (val result = backupEngine.restoreFullApp(temp)) {
            is RestoreResult.Success -> "已恢复 ${result.worldsRestored} 个世界与 ${result.charactersRestored} 份通用人物设定"
            is RestoreResult.Error -> "恢复失败：${result.message}"
        }
    }

    private fun backupTask(task: suspend (File) -> String) = viewModelScope.launch(Dispatchers.IO) {
        if (!backupBusy.compareAndSet(false, true)) return@launch
        var temp: File? = null
        try {
            val staging = File.createTempFile("stardream-backup-", ".zip", app.cacheDir)
            temp = staging
            _backupStatus.value = task(staging)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { _backupStatus.value = "备份操作失败：${e.message}" }
        finally { temp?.delete(); backupBusy.value = false }
    }

    fun clearBackupStatus() {
        _backupStatus.value = null
    }

    fun reportStatus(message: String) { _backupStatus.value = message }
}
