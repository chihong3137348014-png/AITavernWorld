package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.dao.ModuleDao
import com.aitavern.world.data.dao.WorldModuleDao
import com.aitavern.world.data.dao.WorldStateDao
import com.aitavern.world.data.entity.ModuleEntity
import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.domain.engine.module.BuiltInModules
import com.aitavern.world.domain.engine.module.ModuleEngine
import com.aitavern.world.domain.engine.shop.ShopModuleService
import com.aitavern.world.domain.engine.worldstate.WorldStateEngine
import com.aitavern.world.domain.model.ActionSource
import com.aitavern.world.domain.model.ActionType
import com.aitavern.world.domain.model.WorldAction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ModuleViewModel @Inject constructor(
    private val moduleDao: ModuleDao,
    private val worldModuleDao: WorldModuleDao,
    private val moduleEngine: ModuleEngine,
    private val worldStateEngine: WorldStateEngine,
    private val builtInModules: BuiltInModules,
    private val shopModuleService: ShopModuleService,
    private val peoplePanels: com.aitavern.world.data.repository.PeoplePanelRepository,
    private val branches: com.aitavern.world.data.dao.ChatBranchDao,
    private val conversationSettings: com.aitavern.world.data.repository.ConversationSettingsRepository,
    private val stories: com.aitavern.world.data.repository.StoryMemoryRepository
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    private val _libraryModules = MutableStateFlow<List<ModuleEntity>>(emptyList())
    val libraryModules: StateFlow<List<ModuleEntity>> = _libraryModules.asStateFlow()
    private val _libraryLoading = MutableStateFlow(true)
    val libraryLoading = _libraryLoading.asStateFlow()
    private val _libraryError = MutableStateFlow<String?>(null)
    val libraryError = _libraryError.asStateFlow()
    private var libraryJob: Job? = null

    private val _installedModules = MutableStateFlow<List<WorldModuleEntity>>(emptyList())
    val installedModules: StateFlow<List<WorldModuleEntity>> = _installedModules.asStateFlow()
    private val _loadedWorldId = MutableStateFlow<String?>(null)
    val loadedWorldId = _loadedWorldId.asStateFlow()
    private val _worldModulesError = MutableStateFlow<String?>(null)
    val worldModulesError = _worldModulesError.asStateFlow()

    private var worldModulesJob: Job? = null
    private var observedWorldId: String? = null
    private val _installingModuleIds = MutableStateFlow<Set<String>>(emptySet())
    val installingModuleIds: StateFlow<Set<String>> = _installingModuleIds.asStateFlow()

    private val _actionFeedback = MutableStateFlow<String?>(null)
    val actionFeedback: StateFlow<String?> = _actionFeedback.asStateFlow()

    private val _shopGenerating = MutableStateFlow(false)
    val shopGenerating: StateFlow<Boolean> = _shopGenerating.asStateFlow()

    private val _shopError = MutableStateFlow<String?>(null)
    val shopError: StateFlow<String?> = _shopError.asStateFlow()

    init {
        loadLibrary()
    }

    fun loadLibrary() {
        if (libraryJob?.isActive == true) return
        _libraryLoading.value = true
        _libraryError.value = null
        libraryJob = viewModelScope.launch {
            try {
                builtInModules.seedDefaultModules()
                moduleDao.observeAll().collect {
                    _libraryModules.value = it
                    _libraryLoading.value = false
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _libraryError.value = "模块库读取失败：${e.message}"
                _libraryLoading.value = false
            }
        }
    }

    fun loadWorldModules(worldId: String) {
        if (observedWorldId == worldId && worldModulesJob?.isActive == true) return
        worldModulesJob?.cancel()
        observedWorldId = worldId
        _installedModules.value = emptyList()
        _loadedWorldId.value = null
        _worldModulesError.value = null
        worldModulesJob = viewModelScope.launch {
            try {
                worldModuleDao.observeByWorld(worldId).collect {
                    _installedModules.value = it
                    _loadedWorldId.value = worldId
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _worldModulesError.value = "已添加的模块读取失败：${e.message}" }
        }
    }

    fun installToWorld(worldId: String, module: ModuleEntity, generateShopItems: Boolean = false) {
        val operationId = "$worldId/${module.id}"
        if (operationId in _installingModuleIds.value) return
        _installingModuleIds.value = _installingModuleIds.value + operationId
        viewModelScope.launch {
            try {
                // Reuse an existing instance, including its stock, configuration and saved state.
                val existing = worldModuleDao.getInstance(worldId, module.id)
                val instance = existing ?: moduleEngine.installModule(worldId, module.id)
                if (existing != null && !existing.isEnabled) moduleEngine.setModuleEnabled(existing.id, true)
                if (module.moduleType == "PEOPLE_PANEL") branches.getActive(worldId)?.let { peoplePanels.schedule(worldId, it.id) }

                // If this is the SHOP module, trigger AI-powered item generation
                if (existing == null && module.moduleType == "SHOP" && generateShopItems) {
                    _actionFeedback.value = "正在根据世界观「${module.name}」生成道具..."
                    _shopGenerating.value = true
                    _shopError.value = null
                    try {
                        shopModuleService.initializeShopForWorld(instance.id, worldId)
                        _actionFeedback.value = "「${module.name}」装载成功，道具已根据世界观生成完毕"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _shopError.value = "AI 生成失败: ${e.message}。模块已装载，但道具列表为空。"
                        _actionFeedback.value = "「${module.name}」装载成功，但 AI 生成失败: ${e.message}"
                    } finally {
                        _shopGenerating.value = false
                    }
                } else {
                    _actionFeedback.value = when {
                        existing?.isEnabled == true -> "「${module.name}」已在当前世界中"
                        existing != null -> "已重新启用「${module.name}」，原有数据已保留"
                        else -> "已将「${module.name}」装载至当前世界"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionFeedback.value = "装载失败: ${e.message}"
            } finally {
                _installingModuleIds.value = _installingModuleIds.value - operationId
            }
        }
    }

    /**
     * Regenerate shop items using AI (with current world context).
     */
    fun regenerateShopItems(instanceId: String, worldId: String) {
        viewModelScope.launch {
            _shopGenerating.value = true
            _shopError.value = null
            try {
                val newState = shopModuleService.regenerateShop(instanceId, worldId)
                val count = newState.items.size
                _actionFeedback.value = "重新生成了 $count 件道具"
            } catch (e: Exception) {
                _shopError.value = "重新生成失败: ${e.message}"
                _actionFeedback.value = "重新生成失败: ${e.message}"
            } finally {
                _shopGenerating.value = false
            }
        }
    }

    fun toggleModuleEnabled(instanceId: String, currentEnabled: Boolean) {
        viewModelScope.launch {
            moduleEngine.setModuleEnabled(instanceId, !currentEnabled)
        }
    }

    fun uninstallFromWorld(worldId: String, instanceId: String) {
        viewModelScope.launch {
            moduleEngine.uninstallModule(worldId, instanceId)
            _actionFeedback.value = "已卸载模块实例"
        }
    }

    val purchasing = MutableStateFlow(false)

    fun purchaseShopItem(worldId: String, instanceId: String, itemId: String, quantity: Int = 1) {
        if (purchasing.value) return
        purchasing.value = true
        viewModelScope.launch {
            try {
                val branch = branches.getActive(worldId) ?: error("请先打开当前世界的聊天存档后再购买")
                val result = worldStateEngine.executeAction(WorldAction(
                    id = UUID.randomUUID().toString(), worldId = worldId, actionType = ActionType.PURCHASE,
                    source = ActionSource.USER, payload = mapOf("shop_instance_id" to JsonPrimitive(instanceId),
                        "item_id" to JsonPrimitive(itemId), "quantity" to JsonPrimitive(quantity),
                        "branch_id" to JsonPrimitive(branch.id), "actor_name" to JsonPrimitive(conversationSettings.get(branch.id).userName)),
                    timestamp = System.currentTimeMillis(), description = "商店购买"))
                _actionFeedback.value = if (result.success) "购买成功，物品已放入背包" else "购买失败：${result.error}"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _actionFeedback.value = "购买失败：${e.message}" }
            finally { purchasing.value = false }
        }
    }
    /**
     * 命运骰投掷 (D4/D6/D20/D100等) 并向世界广播事件
     */
    fun rollDice(worldId: String, sides: Int, checkReason: String = "常规行动检定") {
        viewModelScope.launch {
            val roll = (1..sides).random()
            val outcome = when {
                sides == 20 && roll == 20 -> "★ 大成功！(Natural 20)"
                sides == 20 && roll == 1 -> "☠ 大失败！(Natural 1)"
                roll >= (sides * 0.6) -> "成功"
                else -> "未通过"
            }

            val action = WorldAction(
                id = UUID.randomUUID().toString(),
                worldId = worldId,
                actionType = ActionType.CUSTOM,
                source = ActionSource.USER,
                payload = mapOf(
                    "custom_type" to JsonPrimitive("DICE_ROLL"),
                    "dice_sides" to JsonPrimitive(sides),
                    "result" to JsonPrimitive(roll),
                    "outcome" to JsonPrimitive(outcome),
                    "reason" to JsonPrimitive(checkReason)
                ),
                timestamp = System.currentTimeMillis(),
                description = "【命运检定】D$sides 掷出 $roll 点 ($outcome) - $checkReason"
            )
            worldStateEngine.executeAction(action)
            _actionFeedback.value = "🎲 D$sides 判定结果: $roll ($outcome)"
        }
    }

    /**
     * 调整与角色好感度
     */
    fun adjustAffection(worldId: String, characterId: String, delta: Int, reason: String) {
        viewModelScope.launch {
            try {
                val branch = requireNotNull(branches.getActive(worldId)) { "请先进入当前世界的故事" }
                val rule = stories.load(worldId, branch.id).relations.forPerson(characterId)
                    .singleOrNull { it.metric == "affection" && it.enabled } ?: error("请在人物档案启用好感度")
                val after = rule.value.toLong() + delta
                require(after in rule.min.toLong()..rule.max.toLong() && delta != 0) { "变化为零或超出范围" }
                val change = com.aitavern.world.domain.model.RelationshipChange(UUID.randomUUID().toString(),
                    characterId, rule.metric, rule.value, after.toInt(), reason)
                stories.saveEdit(worldId, branch.id, com.aitavern.world.domain.model.StoryUpdate(relationships = listOf(change)))
                _actionFeedback.value = "${rule.label} · ${rule.value} → $after"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _actionFeedback.value = e.message ?: "关系变化未保存" }
        }
    }

    fun clearFeedback() {
        _actionFeedback.value = null
    }
}

