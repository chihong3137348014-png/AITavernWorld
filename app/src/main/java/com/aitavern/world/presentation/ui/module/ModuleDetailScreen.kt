package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.ModuleViewModel
import com.aitavern.world.presentation.viewmodel.WorldViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleDetailScreen(
    moduleId: String,
    initialWorldId: String? = null,
    moduleViewModel: ModuleViewModel = hiltViewModel(),
    worldViewModel: WorldViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onCreateWorld: () -> Unit,
    onOpenShop: (String) -> Unit,
    onOpenInventory: (String) -> Unit,
    onOpenGameplay: (String, String) -> Unit = { _, _ -> }
) {
    val modules by moduleViewModel.libraryModules.collectAsState()
    val loading by moduleViewModel.libraryLoading.collectAsState()
    val libraryError by moduleViewModel.libraryError.collectAsState()
    val installed by moduleViewModel.installedModules.collectAsState()
    val loadedWorldId by moduleViewModel.loadedWorldId.collectAsState()
    val worldError by moduleViewModel.worldModulesError.collectAsState()
    val pending by moduleViewModel.installingModuleIds.collectAsState()
    val feedback by moduleViewModel.actionFeedback.collectAsState()
    val worlds by worldViewModel.worlds.collectAsState()
    val worldsLoading by worldViewModel.isLoading.collectAsState()
    val module = modules.find { it.id == moduleId }
    val capability = PlayableModule.fromType(module?.moduleType)
    var selectedWorldId by rememberSaveable(moduleId) { mutableStateOf(initialWorldId.orEmpty()) }
    var pickWorld by rememberSaveable { mutableStateOf(false) }
    val world = worlds.find { it.id == selectedWorldId }
    val instance = installed.find { it.worldId == world?.id && it.moduleId == moduleId }
    val ready = world != null && loadedWorldId == world.id
    val busy = world?.let { "${it.id}/$moduleId" in pending } == true
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(world?.id, capability) {
        if (capability != null) world?.let { moduleViewModel.loadWorldModules(it.id) }
    }
    LaunchedEffect(feedback) { feedback?.let { moduleViewModel.clearFeedback(); snackbar.showSnackbar(it) } }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.APRICOT, title = { Text("模块详情") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") }
    }) }, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (module != null && capability != null) Surface(tonalElevation = 2.dp) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp), contentAlignment = Alignment.Center) {
                Button(onClick = {
                    if (world == null) {
                        if (worlds.isEmpty()) onCreateWorld() else pickWorld = true
                    } else world.let { w ->
                        if (ready && instance?.isEnabled == true) {
                            when (capability) {
                                PlayableModule.SHOP -> onOpenShop(w.id)
                                PlayableModule.INVENTORY -> onOpenInventory(w.id)
                                else -> onOpenGameplay(w.id, capability.type)
                            }
                        } else moduleViewModel.installToWorld(w.id, module, generateShopItems = false)
                    }
                }, enabled = !busy && (if (world == null) !worldsLoading else ready && worldError == null),
                    modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(when {
                        busy -> "添加中…"
                        world == null && worldsLoading -> "正在读取…"
                        world == null && worlds.isEmpty() -> "创建世界"
                        world == null -> "选择世界"
                        worldError != null -> "请重试读取"
                        !ready -> "正在读取…"
                        instance?.isEnabled == true -> "打开${capability.title}"
                        instance != null -> "重新启用"
                        else -> "添加到这个世界"
                    })
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 840.dp).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                libraryError?.let { message -> item {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = moduleViewModel::loadLibrary) { Text("重新读取") }
                } }
                if (module == null && !loading && libraryError == null) item {
                    Text("这份模块已不在本机模块库中。")
                }
                if (module != null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModuleSymbol(module.moduleType)
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text(module.name, style = MaterialTheme.typography.headlineSmall)
                                Text("${moduleTypeLabel(module.moduleType)} · v${module.version}",
                                    Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        ModuleAvailability(capability != null)
                    }
                    item { ModuleDetailSection("模块介绍") {
                        Text(module.catalogDescription().ifBlank { "这份模块还没有填写介绍。" })
                        module.author?.takeIf { it.isNotBlank() }?.let {
                            Text("作者 · ${if (it == "System") "应用内置" else it}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (module.tags.isNotBlank()) Text("标签 · ${module.tags.split(',').joinToString(" / ") { it.trim() }}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } }
                    if (capability != null) {
                        item { ModuleDetailSection("当前能做什么") {
                            val features = if (capability == PlayableModule.ATLAS_PLACES) listOf(
                                "按地区和子地点查看当前存档已记录的剧情地点。",
                                "搜索地点并查看详情，预置设定与存档笔记可单独查阅。"
                            ) else if (capability == PlayableModule.ATLAS_FACTIONS) listOf(
                                "手动登记阵营，记录它与玩家的关系和近况。",
                                "打开预置阵营也可记录本存档近况，世界设定保留原样。"
                            ) else if (capability == PlayableModule.PEOPLE_PANEL) listOf("附近、已遇和玩家面板，世界与身份决定扩展属性。",
                                "每轮剧情后由共用副 AI 更新，失败可重试，主聊天可继续。", "手动编辑、增加属性和锁定；新设定优先生效。") else if (capability.type in com.aitavern.world.data.repository.AtlasKinds.names) listOf(
                                "浏览和搜索世界精选资料，进入独立详情页。", "为当前存档保存笔记；不会自动更新人物或结算物品。"
                            ) else if (capability == PlayableModule.SHOP) listOf(
                                "查看商品、价格和库存，选择数量购买。",
                                "购买后自动扣除金币，并把物品放入背包。",
                                "可手动录入商品，也可在商店里单独发起 AI 补货。"
                            ) else when (capability) {
                                PlayableModule.SPECIAL_FORMATS -> listOf("在聊天里点图标，把查看、回复、评论等行动填入输入框。", "从回复打开聊天、邮箱、论坛、手机应用等界面，查看详情并继续互动。")
                                PlayableModule.INVENTORY -> listOf("查看剧情物品、购买物品与获得来源。", "配置用途后消耗物品、开启礼包或学习图纸。")
                                PlayableModule.QUEST -> listOf("查看当前存档进行中的委托、完成条件和奖励。", "主 AI 判定完成后，剧情出现通知，约定的物品奖励直接入包。")
                                PlayableModule.TERRITORY -> listOf("分别查看每座设施的位置、等级和工程进度。", "确认材料和效果后升级；可立即完成，或等剧情满足条件再标记完工。")
                                PlayableModule.CRAFTING -> listOf("登记设施图纸，用同一张图纸反复建造，逐次消耗背包材料。", "按配方制作物品，成品直接放入背包。")
                                PlayableModule.EXPLORATION -> listOf("设置体力与探索路线。", "按已确认的固定规则消耗体力并获得资源。")
                                PlayableModule.JOURNEY -> listOf("预览入门规则，自动准备背包、领地、探索和制作。", "按当前目标行动，图纸、火把、木屋和新路线依次连起来。")
                                else -> emptyList()
                            }
                            features.forEach { Text("•  $it") }
                        } }
                        item { ModuleDetailSection("使用条件") {
                            Text(if (capability == PlayableModule.PEOPLE_PANEL) "需要当前存档有剧情及可用的副 AI 服务。添加和每轮续写后会请求更新人物资料；不另设模块专用模型。"
                            else if (capability == PlayableModule.ATLAS_PLACES)
                                "添加到世界并开启故事。地图读取当前存档的剧情地点，你也可以在世界档案的「地点」手动添加。"
                            else if (capability == PlayableModule.ATLAS_FACTIONS)
                                "添加到世界并开启故事。任何世界都可手动登记，记录只保存在当前存档。"
                            else if (capability.type in com.aitavern.world.data.repository.AtlasKinds.names)
                                "先添加到世界。五个内置改编世界含精选资料；其他世界暂无资料时会显示空列表。副 AI 自动更新尚未接入。"
                            else if (capability == PlayableModule.SHOP)
                                "先添加到一个世界，再进入商店准备商品和金币。添加本身不会生成商品；AI 补货需要另行确认。"
                            else if (capability == PlayableModule.SPECIAL_FORMATS)
                                "先添加到一个世界，再进入当前聊天。发送行动后由主 AI 生成内容。"
                            else if (capability == PlayableModule.QUEST)
                                "添加到世界后继续剧情。主 AI 根据本轮剧情发布和判断任务。"
                            else if (capability == PlayableModule.JOURNEY) "需要原始迷雾世界书、未开启的新手礼包，以及尚未配置自定义玩法的故事分支。启用前可预览和调整应用建议数值；不会覆盖现有自定义玩法。"
                            else "先添加到一个世界并开启故事。规则中没有写明的数值由你补充确认；未准备材料、体力或图纸时不会执行。装备穿戴和出售尚未接入。")
                            if (capability != PlayableModule.PEOPLE_PANEL && capability != PlayableModule.SPECIAL_FORMATS && capability.type !in com.aitavern.world.data.repository.AtlasKinds.names) Text("金币和商店原始库存由世界共享；剧情获得、物品使用和新玩法按当前聊天分支记录。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } }
                        item {
                            OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("放进哪个世界？", style = MaterialTheme.typography.titleMedium)
                                    when {
                                        worldsLoading && worlds.isEmpty() -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                        worlds.isEmpty() -> {
                                            Text("先创建一个世界，就能把模块放进去。")
                                            OutlinedButton(onClick = onCreateWorld) { Text("创建世界") }
                                        }
                                        else -> {
                                            OutlinedButton(onClick = { pickWorld = true }, modifier = Modifier.fillMaxWidth()) {
                                                Icon(AppIcons.World, null, Modifier.size(20.dp))
                                                Spacer(Modifier.width(10.dp))
                                                Text(world?.name ?: "选择世界", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(when {
                                                world == null -> "请选择要添加的世界。"
                                                worldError != null -> worldError.orEmpty()
                                                !ready -> "正在读取这个世界的模块…"
                                                instance?.isEnabled == true -> "已添加，可直接打开，也能从聊天输入框上方进入。"
                                                instance != null -> "这个世界已添加过，重新启用会保留原有数据。"
                                                else -> "添加后，聊天输入框上方会出现「${capability.title}」入口。"
                                            }, style = MaterialTheme.typography.bodySmall,
                                                color = if (worldError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (worldError != null) TextButton(onClick = { world?.let { moduleViewModel.loadWorldModules(it.id) } }) {
                                                Text("重试读取")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else item {
                        ModuleDetailSection("当前仅可浏览") {
                            Text("已保留这份模块定义，专用操作页面尚未接入。暂时不能添加到世界，也不会在聊天中出现入口。")
                        }
                    }
                }
            }
        }
    }
    if (pickWorld) AlertDialog(onDismissRequest = { pickWorld = false }, title = { Text("选择世界") }, text = {
        LazyColumn { items(worlds, key = { it.id }) { w ->
            TextButton(onClick = { selectedWorldId = w.id; pickWorld = false }, modifier = Modifier.fillMaxWidth()) {
                Text(w.name, modifier = Modifier.weight(1f), color = if (w.id == selectedWorldId)
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (w.id == selectedWorldId) Text("已选", style = MaterialTheme.typography.labelMedium)
            }
        } }
    }, confirmButton = {}, dismissButton = { TextButton(onClick = { pickWorld = false }) { Text("取消") } })
}

@Composable
private fun ModuleDetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}
