package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.InventoryRepository
import com.aitavern.world.domain.model.OwnedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import javax.inject.Inject

data class ItemDetailState(val item: OwnedItem? = null, val loading: Boolean = true, val error: String? = null, val branchId: String? = null)

@HiltViewModel
class ItemDetailViewModel @Inject constructor(repository: InventoryRepository, savedState: SavedStateHandle) : ViewModel() {
    val worldId = savedState.get<String>("worldId").orEmpty()
    val sourceMessageId = savedState.get<String>("message").orEmpty()
    private val itemId = savedState.get<String>("item").orEmpty()
    val state = repository.observe(worldId, savedState.get<String>("branch")).map { inventory ->
        val item = inventory.items.firstOrNull { it.id == itemId }
        val error = inventory.readError ?: when {
            item == null -> "当前背包中没有这件物品。来源剧情可能已被修改、删除或重新生成。"
            sourceMessageId.isNotBlank() && item.origins.none { it.messageId == sourceMessageId } -> "这段剧情没有已保存的物品获得记录。"
            else -> null
        }
        ItemDetailState(item.takeIf { error == null }, loading = false, error = error, branchId = inventory.branchId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ItemDetailState())
}
