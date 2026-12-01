package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.repository.InventoryRepository
import com.aitavern.world.domain.engine.shop.ShopItem
import com.aitavern.world.domain.engine.shop.ShopState
import com.aitavern.world.domain.engine.shop.ShopModuleService
import com.aitavern.world.domain.engine.worldstate.WorldStateEngine
import com.aitavern.world.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

fun formatBalance(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, value)

@HiltViewModel
class CommerceViewModel @Inject constructor(private val database: AppDatabase, private val engine: WorldStateEngine,
    private val shopService: ShopModuleService, private val inventoryRepository: InventoryRepository) : ViewModel() {
    val inventory = MutableStateFlow(InventoryState())
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private var observation: Job? = null
    private var currentWorld: String? = null
    private var currentBranch: String? = null
    fun load(worldId: String, branchId: String? = null) {
        if (currentWorld == worldId && currentBranch == branchId && observation?.isActive == true) return
        observation?.cancel(); currentWorld = worldId; currentBranch = branchId; inventory.value = InventoryState()
        observation = viewModelScope.launch {
            inventoryRepository.observe(worldId, branchId).collect { inventory.value = it }
        }
    }
    fun setBalance(worldId: String, input: String, onSaved: () -> Unit) = viewModelScope.launch {
        if (saving.value) return@launch
        saving.value = true; error.value = null
        try {
            val amount = input.toLongOrNull()?.takeIf { it in 0..1_000_000_000L } ?: error("请填写 0 到 1000000000 的整数")
            val result = engine.executeAction(WorldAction(UUID.randomUUID().toString(), worldId, ActionType.VARIABLE_SET,
                ActionSource.USER, mapOf("name" to JsonPrimitive("player.gold"), "value" to JsonPrimitive(amount),
                    "value_type" to JsonPrimitive("NUMBER"), "scope" to JsonPrimitive("CHARACTER"), "scope_id" to JsonPrimitive("player")),
                System.currentTimeMillis(), "手动设定金币余额"))
            check(result.success) { result.error.orEmpty() }; onSaved()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = e.message }
        finally { saving.value = false }
    }
    fun addItem(worldId: String, instanceId: String, item: ShopItem, onSaved: () -> Unit) = viewModelScope.launch {
        if (saving.value) return@launch
        saving.value = true; error.value = null
        try {
            require(item.name.isNotBlank() && item.price >= 0 && item.stock in -1..1_000_000) { "请检查商品名称、价格和库存" }
            database.withTransaction {
                val instance = database.worldModuleDao().getById(instanceId) ?: error("商店不存在")
                require(instance.worldId == worldId && instance.isEnabled) { "商店已停用或不属于当前世界" }
                shopService.addItem(instanceId, item)
            }
            onSaved()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = e.message }
        finally { saving.value = false }
    }
}
