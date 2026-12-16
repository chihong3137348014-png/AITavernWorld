package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.dao.PresetDao
import com.aitavern.world.data.entity.PresetEntity
import com.aitavern.world.data.entity.ChatBranchEntity
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.data.repository.DuoControls
import com.aitavern.world.data.repository.DuoPanel
import com.aitavern.world.data.repository.DuoPreset
import com.aitavern.world.domain.engine.chat.ChatEngine
import com.aitavern.world.domain.engine.event.EventBus
import com.aitavern.world.domain.engine.regex.StRegexRuleProvider
import com.aitavern.world.domain.engine.version.VersionEngine
import com.aitavern.world.domain.model.AIStreamEvent
import com.aitavern.world.domain.model.GenerationStatus
import com.aitavern.world.domain.model.PromptBudgetExceeded
import com.aitavern.world.domain.model.PromptBudgetReport
import com.aitavern.world.domain.model.StRegexScript
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatEngine: ChatEngine,
    private val versionEngine: VersionEngine,
    private val eventBus: EventBus,
    private val conversationRepository: com.aitavern.world.data.repository.ConversationSettingsRepository,
    private val storyRepository: com.aitavern.world.data.repository.StoryMemoryRepository,
    private val worldDao: com.aitavern.world.data.dao.WorldDao,
    private val inventoryRepository: com.aitavern.world.data.repository.InventoryRepository,
    private val diagnostics: com.aitavern.world.data.repository.DiagnosticRepository? = null,
    private val regexRuleProvider: StRegexRuleProvider? = null,
    private val presetDao: PresetDao? = null,
    private val cardWorlds: com.aitavern.world.data.repository.CardWorldRepository? = null,
) : ViewModel() {

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val messages: StateFlow<List<MessageEntity>> = _messages.asStateFlow()
    private val _displayRules = MutableStateFlow<List<StRegexScript>>(emptyList())
    val displayRules = _displayRules.asStateFlow()
    private val _duoControls = MutableStateFlow<DuoControls?>(null)
    val duoControls = _duoControls.asStateFlow()
    private val _duoSaving = MutableStateFlow(false)
    val duoSaving = _duoSaving.asStateFlow()

    private val _generationStatus = MutableStateFlow(GenerationStatus.IDLE)
    val generationStatus: StateFlow<GenerationStatus> = _generationStatus.asStateFlow()

    private val _currentBranch = MutableStateFlow<ChatBranchEntity?>(null)
    val currentBranch: StateFlow<ChatBranchEntity?> = _currentBranch.asStateFlow()

    private val _streamingContent = MutableStateFlow("")
    val streamingContent: StateFlow<String> = _streamingContent.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val error = MutableStateFlow<String?>(null)
    private val _lastPromptBudget = MutableStateFlow<PromptBudgetReport?>(null)
    val lastPromptBudget = _lastPromptBudget.asStateFlow()
    val promptBudgetError = MutableStateFlow<PromptBudgetReport?>(null)
    val worldName = MutableStateFlow("世界剧情")
    val cardOpenings = MutableStateFlow<List<com.aitavern.world.data.repository.CardOpening>>(emptyList())
    val openingBusy = MutableStateFlow(false)
    val conversationSettings = MutableStateFlow(com.aitavern.world.domain.model.ConversationSettings())
    val hasIdentityOverride = MutableStateFlow(false)
    val storySnapshot = MutableStateFlow(com.aitavern.world.domain.model.StorySnapshot())
    val inventory = MutableStateFlow(com.aitavern.world.domain.model.InventoryState())
    val resettingStory = MutableStateFlow(false)
    private var inventoryObservation: Job? = null
    private var storyObservation: Job? = null
    private fun observeStory() {
        val worldId = currentWorldId
        val branchId = currentBranchId
        inventoryObservation?.cancel()
        inventory.value = com.aitavern.world.domain.model.InventoryState()
        inventoryObservation = viewModelScope.launch {
            inventoryRepository.observe(worldId, branchId).collect { inventory.value = it }
        }
        storyObservation?.cancel()
        storySnapshot.value = com.aitavern.world.domain.model.StorySnapshot()
        storyObservation = viewModelScope.launch {
            try { storyRepository.observe(worldId, branchId).collect { storySnapshot.value = it } }
            catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; error.value = "读取剧情记忆失败：${e.message}" }
        }
    }

    fun saveConversationSettings(settings: com.aitavern.world.domain.model.ConversationSettings) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        try {
            conversationRepository.save(settings, currentBranchId)
            conversationSettings.value = settings; hasIdentityOverride.value = true
        } catch (e: Exception) { error.value = "保存失败：${e.message}" }
    }
    fun resetConversationSettings() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        try {
            conversationRepository.reset(currentBranchId)
            conversationSettings.value = conversationRepository.global.value; hasIdentityOverride.value = false
        } catch (e: Exception) { error.value = "重置失败：${e.message}" }
    }
    private fun refreshIdentity() {
        conversationSettings.value = conversationRepository.get(currentBranchId)
        hasIdentityOverride.value = conversationRepository.hasOverride(currentBranchId)
    }

    private var currentWorldId: String = ""
    private var currentBranchId: String = ""
    private var streamingJob: Job? = null
    private var messageObservation: Job? = null

    init {
        viewModelScope.launch {
            presetDao?.observeDefault()?.collectLatest { preset ->
                _duoControls.value = if (preset?.id != DuoPreset.ID) null else withContext(Dispatchers.Default) {
                    runCatching { DuoPreset.controls(preset) }.getOrNull()
                }
            }
        }
        viewModelScope.launch {
            chatEngine.generationStatus.collect { status ->
                _generationStatus.value = status
                if (status == GenerationStatus.IDLE || status == GenerationStatus.COMPLETED) _streamingContent.value = ""
            }
        }
        viewModelScope.launch {
            conversationRepository.global.collect { settings ->
                if (currentBranchId.isNotEmpty() && !conversationRepository.hasOverride(currentBranchId)) conversationSettings.value = settings
            }
        }
    }

    fun changeDuoMode(key: String) = saveDuo { dao, preset ->
        val next = withContext(Dispatchers.Default) { DuoPreset.withMode(preset, key) }
        dao.replaceActivePromptOrder(preset.id, preset.promptOrder, next, System.currentTimeMillis())
    }

    fun changeDuoPanel(panel: DuoPanel, enabled: Boolean) = saveDuo { dao, preset ->
        val next = withContext(Dispatchers.Default) { DuoPreset.withPanel(preset, panel, enabled) }
        dao.replaceActiveSource(preset.id, requireNotNull(preset.sourceJson), next, System.currentTimeMillis())
    }

    private fun saveDuo(write: suspend (PresetDao, PresetEntity) -> Int) = viewModelScope.launch {
        val dao = presetDao ?: return@launch
        if (_duoSaving.value || _generationStatus.value == GenerationStatus.STREAMING) return@launch
        _duoSaving.value = true
        try {
            val preset = checkNotNull(dao.getDefault()) { "当前预设已经切换" }
            check(preset.id == DuoPreset.ID) { "当前预设已经切换" }
            check(write(dao, preset) == 1) { "预设已在其他页面更新，请再试一次" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = "双人成行设置保存失败：${e.message}"
        } finally {
            _duoSaving.value = false
        }
    }

    fun loadChat(worldId: String, branchId: String, overviewOpening: Int? = null,
        onOverviewOpeningHandled: (Boolean) -> Unit = {},
    ) {
        if (currentBranchId.isNotEmpty() && currentBranchId != branchId) stopGeneration()
        if (currentBranchId != branchId || currentWorldId != worldId) {
            _lastPromptBudget.value = null
            promptBudgetError.value = null
        }
        messageObservation?.cancel()
        _messages.value = emptyList()
        _displayRules.value = emptyList()
        cardOpenings.value = emptyList()
        worldName.value = "正在打开世界"
        currentWorldId = worldId
        currentBranchId = branchId
        refreshIdentity()
        observeStory()
        _isLoading.value = true

        messageObservation = viewModelScope.launch {
            worldName.value = worldDao.getById(worldId)?.name ?: "世界剧情"
            // Load branch info
            val branches = versionEngine.getBranches(worldId)
            _currentBranch.value = branches.find { it.id == branchId }
            cardOpenings.value = try {
                withContext(kotlinx.coroutines.Dispatchers.Default) {
                    cardWorlds?.character(worldId)?.let {
                        com.aitavern.world.data.repository.CardWorldRepository.openings(it)
                    }.orEmpty()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error.value = "原卡开场白读取失败。"
                emptyList()
            }
            if (overviewOpening != null && cardWorlds != null) {
                val dedicatedPage = try {
                    cardWorlds.startFromOverview(worldId, branchId, overviewOpening, conversationRepository.get(branchId).userName)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error.value = "无法使用这个开场：${e.message}"
                    false
                }
                onOverviewOpeningHandled(dedicatedPage)
            }
            _displayRules.value = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    regexRuleProvider?.rulesForWorld(worldId).orEmpty()
                        .filter { !it.disabled && (!it.promptOnly || it.markdownOnly) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error.value = "卡片显示规则读取失败，已显示聊天原文。"
                emptyList()
            }

            // Observe messages reactively
            chatEngine.observeMessages(branchId).collect { messageList ->
                _messages.value = messageList
                _isLoading.value = false
                messageList.filter { it.role == "ASSISTANT" && !it.isDeleted }.takeLast(20).forEach { row ->
                    diagnostics?.output(row.content, worldId, branchId, row.id)
                }
            }
        }

    }

    fun sendMessage(text: String) {
        if (resettingStory.value || openingBusy.value) return
        startMessage(text)
    }

    fun chooseCardOpening(index: Int, onStarted: () -> Unit) = viewModelScope.launch {
        val repository = cardWorlds ?: return@launch
        if (openingBusy.value || resettingStory.value || _isLoading.value || streamingJob?.isActive == true) return@launch
        val world = currentWorldId
        val branch = currentBranchId
        openingBusy.value = true
        try {
            repository.start(world, branch, index, conversationRepository.get(branch).userName)
            if (currentWorldId == world && currentBranchId == branch) onStarted()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = "无法使用这个开场：${e.message}"
        } finally {
            openingBusy.value = false
        }
    }

    fun rewindStory(toStart: Boolean, onReady: (String) -> Unit) = viewModelScope.launch {
        if (resettingStory.value || _isLoading.value) return@launch
        resettingStory.value = true
        try {
            val running = streamingJob
            stopGeneration()
            running?.join()
            val settings = conversationRepository.get(currentBranchId)
            val preserveSettings = conversationRepository.hasOverride(currentBranchId)
            val branch = versionEngine.rewindStory(currentWorldId, currentBranchId, toStart)
            if (preserveSettings) conversationRepository.save(settings, branch.id)
            loadChat(currentWorldId, branch.id)
            onReady(branch.id)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error.value = "回溯剧情失败：${e.message}"
        } finally { resettingStory.value = false }
    }

    /** Starts a reply from the saved use action, without creating or executing it again. */
    fun replyToUsedItem(messageId: String): Boolean {
        if (_isLoading.value || streamingJob?.isActive == true) return false
        val action = _messages.value.find { it.id == messageId } ?: return false
        if (_messages.value.lastOrNull()?.id != messageId || action.role != "USER" || action.isDeleted) {
            error.value = "使用记录已保存，聊天已有后续内容，请从当前剧情继续。"
            return true
        }
        startMessage(action.content, action.id)
        return true
    }

    fun retryLastInput() {
        if (_generationStatus.value != GenerationStatus.FAILED) return
        val last = _messages.value.lastOrNull()?.takeIf { it.role == "USER" && !it.isDeleted } ?: return
        startMessage(last.content, last.id)
    }

    private fun startMessage(text: String, existingUserMessageId: String? = null) {
        if (text.isBlank() || currentWorldId.isEmpty() || streamingJob?.isActive == true || resettingStory.value) return

        streamingJob = viewModelScope.launch {
            _streamingContent.value = ""
            _generationStatus.value = GenerationStatus.STREAMING

            try {
                val flow = chatEngine.sendMessage(
                    worldId = currentWorldId,
                    branchId = currentBranchId,
                    userContent = text,
                    existingUserMessageId = existingUserMessageId,
                    onPromptBudget = { _lastPromptBudget.value = it },
                )
                flow.collect { event ->
                    when (event) {
                        is AIStreamEvent.ContentDelta -> {
                            _streamingContent.value += event.text
                        }
                        is AIStreamEvent.ContentComplete -> {
                            _streamingContent.value = event.fullText
                        }
                        is AIStreamEvent.StreamStart -> {
                            _streamingContent.value = ""
                        }
                        is AIStreamEvent.StreamEnd -> {
                            _generationStatus.value = GenerationStatus.COMPLETED
                            _streamingContent.value = ""
                        }
                        is AIStreamEvent.Error -> {
                            error.value = event.message
                            _generationStatus.value = GenerationStatus.FAILED
                            _streamingContent.value = ""
                        }
                    }
                }
            } catch (e: Exception) {
                reportPreparationFailure(e, "生成失败，请检查连接与预设")
            }
        }
    }

    fun regenerate(messageId: String) {
        if (resettingStory.value || streamingJob?.isActive == true) return
        streamingJob = viewModelScope.launch {
            _streamingContent.value = ""
            _generationStatus.value = GenerationStatus.STREAMING

            try {
                val flow = chatEngine.regenerate(
                    worldId = currentWorldId,
                    branchId = currentBranchId,
                    messageId = messageId,
                    onPromptBudget = { _lastPromptBudget.value = it },
                )
                flow.collect { event ->
                    when (event) {
                        is AIStreamEvent.ContentDelta -> {
                            _streamingContent.value += event.text
                        }
                        is AIStreamEvent.ContentComplete -> {
                            _streamingContent.value = event.fullText
                        }
                        is AIStreamEvent.StreamEnd -> {
                            _generationStatus.value = GenerationStatus.COMPLETED
                            _streamingContent.value = ""
                        }
                        is AIStreamEvent.Error -> {
                            error.value = event.message
                            _generationStatus.value = GenerationStatus.FAILED
                        }
                        is AIStreamEvent.StreamStart -> {
                            _streamingContent.value = ""
                        }
                    }
                }
            } catch (e: Exception) {
                reportPreparationFailure(e, "重新生成失败")
            }
        }
    }

    fun continueGeneration() {
        if (resettingStory.value || streamingJob?.isActive == true) return
        streamingJob = viewModelScope.launch {
            _generationStatus.value = GenerationStatus.STREAMING

            try {
                val flow = chatEngine.continueGeneration(
                    worldId = currentWorldId,
                    branchId = currentBranchId,
                    onPromptBudget = { _lastPromptBudget.value = it },
                )
                flow.collect { event ->
                    when (event) {
                        is AIStreamEvent.ContentDelta -> {
                            _streamingContent.value += event.text
                        }
                        is AIStreamEvent.ContentComplete -> {
                            _streamingContent.value = event.fullText
                        }
                        is AIStreamEvent.StreamEnd -> {
                            _generationStatus.value = GenerationStatus.COMPLETED
                            _streamingContent.value = ""
                        }
                        is AIStreamEvent.Error -> {
                            error.value = event.message
                            _generationStatus.value = GenerationStatus.FAILED
                        }
                        is AIStreamEvent.StreamStart -> {
                            _streamingContent.value = ""
                        }
                    }
                }
            } catch (e: Exception) {
                reportPreparationFailure(e, "续写失败")
            }
        }
    }

    private suspend fun reportPreparationFailure(failure: Exception, fallback: String) {
        if (failure is CancellationException) throw failure
        if (failure is PromptBudgetExceeded) {
            _lastPromptBudget.value = failure.report
            promptBudgetError.value = failure.report
        } else error.value = failure.message ?: fallback
        _generationStatus.value = GenerationStatus.FAILED
        _streamingContent.value = ""
        diagnostics?.failure("CHAT_PREPARE", failure, "Ason", currentWorldId, currentBranchId)
    }

    fun stopGeneration() {
        streamingJob?.cancel()
        streamingJob = null
        chatEngine.stopGeneration()
        _generationStatus.value = GenerationStatus.IDLE
        _streamingContent.value = ""
    }

    fun editMessage(id: String, content: String) {
        viewModelScope.launch {
            try { chatEngine.editMessage(id, content) }
            catch (e: Exception) { error.value = "修改剧情失败：${e.message}" }
        }
    }

    fun deleteMessage(id: String) {
        viewModelScope.launch {
            chatEngine.deleteMessage(id)
        }
    }

    fun createBranch(fromMessageId: String, name: String) {
        viewModelScope.launch {
            val branch = versionEngine.createBranch(
                worldId = currentWorldId,
                fromMessageId = fromMessageId,
                branchName = name
            )
            _currentBranch.value = branch
            currentBranchId = branch.id
            refreshIdentity()
            observeStory()
            stopGeneration()
            messageObservation?.cancel()
            // Reload messages for the new branch
            messageObservation = viewModelScope.launch {
                chatEngine.observeMessages(branch.id).collect { messageList -> _messages.value = messageList }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        streamingJob?.cancel()
    }
}
