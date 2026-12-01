package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.InventoryRepository
import com.aitavern.world.domain.engine.worldstate.WorldStateEngine
import com.aitavern.world.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class GameplayViewModel @Inject constructor(repository: InventoryRepository, private val engine: WorldStateEngine,
    saved: SavedStateHandle, private val identity: com.aitavern.world.data.repository.ConversationSettingsRepository) : ViewModel() {
    val worldId = saved.get<String>("worldId").orEmpty()
    val kind = saved.get<String>("kind").orEmpty()
    val mode = saved.get<String>("mode").orEmpty()
    val itemId = saved.get<String>("item").orEmpty()
    val state = repository.observe(worldId, saved.get<String>("branch"))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InventoryState())
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _done = MutableStateFlow(false)
    val done = _done.asStateFlow()
    var usedMessageId: String? = null
        private set
    var usedBranchId: String? = null
        private set
    fun consumeDone() { _done.value = false }
    fun report(message: String) { _error.value = message }
    fun submit(command: GameplayCommand) {
        if (_busy.value || _done.value) return
        val branch = state.value.branchId ?: return report("请先为这个世界开启一条故事主线")
        _busy.value = true; _error.value = null
        viewModelScope.launch {
            try {
                val effective = if (command.kind == "USE" && state.value.gameplay.rules[command.itemId]?.mode == "OPEN")
                    command.copy(kind = "USE_STORY") else command
                val actionId = UUID.randomUUID().toString()
                val result = engine.executeAction(WorldAction(actionId, worldId, ActionType.GAMEPLAY,
                    ActionSource.USER, buildJsonObject { put("branch_id", branch); put("actor_name", identity.get(branch).userName)
                        put("command", Json.encodeToJsonElement(GameplayCommand.serializer(), effective)) },
                    System.currentTimeMillis()))
                if (result.success) {
                    val used = effective.kind in listOf("USE", "USE_STORY")
                    usedMessageId = if (used) "gameplay-$actionId" else null
                    usedBranchId = if (used) branch else null
                    _done.value = true
                } else _error.value = result.error?.removePrefix("Action execution failed: ")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _error.value = "没有保存成功：${e.message}"
            } finally { _busy.value = false }
        }
    }
}
