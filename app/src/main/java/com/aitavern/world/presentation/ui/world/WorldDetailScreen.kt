package com.aitavern.world.presentation.ui.world

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.data.repository.CardOpening
import com.aitavern.world.data.repository.CardWorldRepository
import com.aitavern.world.domain.model.NativeWorldOpening
import com.aitavern.world.domain.model.StorySnapshot
import com.aitavern.world.domain.model.StoryPerson
import com.aitavern.world.domain.model.StoryUpdate
import com.aitavern.world.presentation.ui.common.*
import com.aitavern.world.presentation.viewmodel.WorldViewModel
import kotlinx.serialization.json.*
import com.aitavern.world.presentation.ui.module.PlayableModule

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldDetailScreen(
    worldId: String, viewModel: WorldViewModel,
    moduleViewModel: com.aitavern.world.presentation.viewmodel.ModuleViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
    characterViewModel: com.aitavern.world.presentation.viewmodel.CharacterViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
    onNavigateBack: () -> Unit, onEnterChat: (String, Int?) -> Unit,
    onNavigateToCharacters: () -> Unit, onNavigateToModules: () -> Unit, onOpenShop: (String) -> Unit = {}, onOpenInventory: (String) -> Unit = {},
    onOpenWorldbook: (String) -> Unit = {}, onOpenGameplay: (String) -> Unit = {}, onEditWorld: () -> Unit = {},
    onOpenCharacter: (String) -> Unit = {},
) {
    val world by viewModel.currentWorld.collectAsState()
    val covers by viewModel.worldCovers.collectAsState()
    val opacities by viewModel.worldBackgroundOpacities.collectAsState()
    val cover = covers[worldId]
    val opacity = opacities[worldId] ?: DEFAULT_WORLD_BACKGROUND_OPACITY
    var showBackground by rememberSaveable(worldId) { mutableStateOf(false) }
    val installed by moduleViewModel.installedModules.collectAsState()
    val library by moduleViewModel.libraryModules.collectAsState()
    val playable = installed.filter { PlayableModule.fromInstance(it, library.find { m -> m.id == it.moduleId }?.moduleType) != null }
    val characters by characterViewModel.characters.collectAsState()
    val bindings by characterViewModel.worldCharacters.collectAsState()
    val importedCard = bindings.any { it.worldId == worldId && it.isActive && CardWorldRepository.isImportedCard(it.instanceData) }
    val openings by produceState(emptyList<CardOpening>(), world, importedCard) {
        value = world?.takeIf { it.id == worldId }?.let { viewModel.openingPreviews(it) }.orEmpty()
    }
    var openingIndex by rememberSaveable(worldId) { mutableIntStateOf(0) }
    val selectedOpening = openingIndex.coerceIn(0, openings.lastIndex.coerceAtLeast(0))
    val story by viewModel.storySnapshot.collectAsState()
    val branches by viewModel.branches.collectAsState()
    val branch by viewModel.activeBranch.collectAsState()
    val error by viewModel.error.collectAsState()
    val characterStatus by characterViewModel.importStatus.collectAsState()
    val archiveBusy by viewModel.archiveBusy.collectAsState()
    val archiveError by viewModel.archiveError.collectAsState()
    val personGenerationSettings by viewModel.personGenerationSettings.collectAsState()
    var archiveDraft by remember(worldId, branch?.id) { mutableStateOf<StoryUpdate?>(null) }
    var relationDraft by remember(worldId, branch?.id) { mutableStateOf<RelationshipDraft?>(null) }
    var showPersonGeneration by remember(worldId, branch?.id) { mutableStateOf(false) }
    fun openDraft(update: StoryUpdate) {
        viewModel.archiveError.value = null
        archiveDraft = update
    }
    var showBranches by rememberSaveable { mutableStateOf(false) }
    var renameBranchId by rememberSaveable(worldId) { mutableStateOf<String?>(null) }
    var tab by rememberSaveable(worldId) { mutableIntStateOf(0) }
    val immersive = cover != null && opacity > 0f
    val colors = MaterialTheme.colorScheme
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); viewModel.error.value = null } }
    LaunchedEffect(archiveError, archiveDraft == null, relationDraft == null, showPersonGeneration) {
        if (archiveDraft == null && relationDraft == null && !showPersonGeneration) archiveError?.let { snackbar.showSnackbar(it); viewModel.archiveError.value = null }
    }
    LaunchedEffect(characterStatus) {
        (characterStatus as? com.aitavern.world.presentation.viewmodel.CharacterViewModel.ImportStatus.Failure)
            ?.let { snackbar.showSnackbar(it.message) }
    }
    LaunchedEffect(worldId) {
        viewModel.selectWorld(worldId); moduleViewModel.loadWorldModules(worldId); characterViewModel.loadWorldCharacters(worldId)
    }
    Box(Modifier.fillMaxSize()) {
    WorldCoverBackdrop(cover, opacity, Modifier.matchParentSize(), immersive)
    Scaffold(snackbarHost = { SnackbarHost(snackbar) },
        topBar = { CompactToolbar(title = world?.name?.takeIf { tab != 0 },
            navigation = { OverviewIconButton(immersive, onClick = onNavigateBack) { Icon(AppIcons.Back, "返回世界书架") } },
            containerColor = if (immersive) Color.Transparent else colors.background,
            contentColor = if (immersive) TideCoverText else colors.onBackground) {
                if (cover != null) OverviewIconButton(immersive, onClick = { showBackground = true }) {
                    Icon(Icons.Outlined.Image, "封面背景")
                }
                OverviewIconButton(immersive, onClick = onEditWorld, enabled = world != null) { Icon(Icons.Outlined.Edit, "编辑世界") }
                if (immersive) FilledTonalButton(onClick = { onOpenWorldbook(worldId) }, shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.surface, contentColor = colors.onSurface)) {
                    Text("世界书")
                } else TextButton(onClick = { onOpenWorldbook(worldId) }) { Text("世界书") }
            } },
        bottomBar = { Surface(color = if (immersive) Color.Transparent else colors.surface,
            contentColor = if (immersive) TideCoverText else colors.onSurface) {
            Column(Modifier.navigationBarsPadding()) {
                if (!immersive) Divider(color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { showBranches = true }, enabled = branches.isNotEmpty(),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer)) {
                        Icon(Icons.Outlined.AltRoute, "选择剧情分支", Modifier.size(19.dp))
                        branch?.let { Spacer(Modifier.width(6.dp)); Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Button(onClick = { world?.let { onEnterChat(it.id, selectedOpening.takeIf { openings.isNotEmpty() }) } },
                        enabled = world != null && branch != null,
                        modifier = Modifier.heightIn(min = 50.dp).weight(1.6f), shape = MaterialTheme.shapes.medium,
                        colors = if (immersive) ButtonDefaults.buttonColors(containerColor = TideCoverAction,
                            contentColor = TideCoverActionInk) else ButtonDefaults.buttonColors()) {
                        Text("进入世界剧情")
                    }
                }
            }
        } }, containerColor = Color.Transparent
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Surface(color = if (immersive) Color.Transparent else colors.background, contentColor = colors.onBackground) {
                val accent = when (tab) {
                    1 -> TideAccent.LILAC
                    3 -> TideAccent.APRICOT
                    else -> TideAccent.BLUE
                }
                ShelfTabs(listOf("概览", "人物", "记忆", "模块"), tab, accent) { tab = it }
            }
            when (tab) {
                0 -> {
                    HubTab(world, story, playable.size, importedCard, immersive, openings, selectedOpening,
                        onSelectOpening = { openingIndex = it }) { tab = 2 }
                }
                1 -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item { SubpagePanel(TideAccent.LILAC) {
                        Button(onClick = { viewModel.archiveError.value = null; showPersonGeneration = true },
                            enabled = !archiveBusy && branch != null, modifier = Modifier.fillMaxWidth()) {
                            Text(if (archiveBusy && archiveDraft == null) "正在处理…" else "按世界观生成人物")
                        }
                        TextButton(onClick = { openDraft(StoryUpdate(npcs = listOf(StoryPerson("person-${java.util.UUID.randomUUID()}")))) },
                            enabled = !archiveBusy && branch != null) { Text("手动添加人物") }
                    } }
                    if (story.people.isEmpty()) item { SubpagePanel(TideAccent.LILAC) {
                        StoryEmptyState(Icons.Outlined.People, "人物会在故事中登场", "先进入世界展开故事。有效的剧情记录保存后，人物会出现在这里。")
                    } }
                    items(story.people.values.toList().reversed(), key = { "story-${it.key}" }) { person ->
                        Card(onClick = { openDraft(StoryUpdate(npcs = listOf(person))) }, enabled = branch != null && !archiveBusy,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TierHighlightedText(person.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                                person.description?.takeIf { it.isNotBlank() }?.let { TierHighlightedText(it, style = MaterialTheme.typography.bodyMedium) }
                                val tracked = story.relations.trackedFields(person.key)
                                person.details.filterKeys { it !in tracked }.forEach { (label, value) ->
                                    if (value.isNotBlank()) TierHighlightedText("$label · $value", style = MaterialTheme.typography.bodyMedium)
                                }
                                person.locationKey?.let { Text("所在地点 · ${story.locations[it]?.name ?: "未知"}",
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                                RelationshipProfile(story.relations, person.key, archiveBusy || branch?.worldId != worldId) { draft ->
                                    viewModel.archiveError.value = null
                                    relationDraft = draft
                                }
                            }
                        }
                    }
                    item { SubpagePanel(TideAccent.LILAC) {
                        OutlinedButton(onClick = onNavigateToCharacters, modifier = Modifier.fillMaxWidth()) { Text("打开人物库") }
                    } }
                    items(characters, key = { it.id }) { character ->
                        val binding = bindings.firstOrNull { it.characterId == character.id && it.isActive }
                        val joined = binding != null
                        val bookEnabled = binding?.let { runCatching {
                            (Json.parseToJsonElement(it.instanceData).jsonObject["characterBookEnabled"] as? JsonPrimitive)?.booleanOrNull != false
                        }.getOrDefault(true) } ?: true
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    TextButton(onClick = { onOpenCharacter(character.id) }, contentPadding = PaddingValues(0.dp)) {
                                        TierHighlightedText(character.name, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(if (joined) "已加入这个世界" else "可带入的人物", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (character.characterBook != null)
                                        Text(if (!joined) "加入时接入随卡世界书" else if (bookEnabled) "随卡设定已启用" else "随卡设定已停用", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    if (joined && character.characterBook != null) TextButton(onClick = {
                                        characterViewModel.setCharacterBookEnabled(worldId, character.id, !bookEnabled)
                                    }) { Text(if (bookEnabled) "停用随卡设定" else "启用随卡设定") }
                                }
                                TextButton(onClick = {
                                    if (joined) characterViewModel.removeFromWorld(worldId, character.id)
                                    else characterViewModel.addToWorld(worldId, character.id)
                                }) { Text(if (joined) "退出" else "加入") }
                            }
                        }
                    }
                }
                2 -> StoryMemoryView(story, initialTab = 3, overCover = immersive, worldId = worldId,
                    onEdit = if (branch != null) ::openDraft else null, busy = archiveBusy,
                    onGenerateCalendar = { branch?.let { viewModel.generateStoryCalendar(worldId, it.id, ::openDraft) } })
                3 -> ModulesTab(playable, onNavigateToModules,
                    { id, current -> moduleViewModel.toggleModuleEnabled(id, current) },
                    { id -> moduleViewModel.uninstallFromWorld(worldId, id) }, { onOpenShop(worldId) }, { onOpenInventory(worldId) }, onOpenGameplay,
                    { instance -> PlayableModule.fromInstance(instance, library.find { it.id == instance.moduleId }?.moduleType)!! })
            }
        }
    }
    }
    if (showBackground && cover != null) WorldBackgroundDialog(cover, opacity, { showBackground = false },
        { viewModel.setWorldBackgroundOpacity(worldId, it) }, immersive = true)
    val currentBranch = branch
    if (showPersonGeneration && currentBranch != null) {
        PersonGenerationPicker(personGenerationSettings, archiveBusy, archiveError, viewModel.personGenerationLoadError,
            onClose = { showPersonGeneration = false; viewModel.archiveError.value = null },
            onGenerate = { ids -> viewModel.generateStoryPerson(worldId, currentBranch.id, ids) {
                showPersonGeneration = false
                openDraft(it)
            } },
            onUpdate = { change, onDone -> viewModel.updatePersonGeneration(change, onDone) })
    }
    relationDraft?.let { draft ->
        RelationshipEditor(draft, story, archiveBusy, archiveError,
            onClose = { relationDraft = null; viewModel.archiveError.value = null },
            onSave = { update -> branch?.let { viewModel.saveStoryEdit(worldId, it.id, update) { relationDraft = null } } })
    }
    archiveDraft?.let { draft ->
        StoryArchiveEditor(story, draft, busy = archiveBusy, error = archiveError,
            onClose = { archiveDraft = null; viewModel.archiveError.value = null },
            onSave = { update -> branch?.let { viewModel.saveStoryEdit(worldId, it.id, update) { archiveDraft = null } } })
    }
    if (showBranches && renameBranchId == null) AlertDialog(onDismissRequest = { showBranches = false }, title = { Text("剧情分支") },
        text = { LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("选择你想继续的故事。各分支分别保存后续剧情记忆。", style = MaterialTheme.typography.bodySmall) }
            items(branches, key = { it.id }) { candidate ->
                val selected = candidate.id == branch?.id
                OutlinedCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { viewModel.switchBranch(worldId, candidate.id); showBranches = false },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(candidate.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (selected) Icon(Icons.Default.Check, "当前分支", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { renameBranchId = candidate.id }) {
                            Icon(Icons.Outlined.Edit, "重命名分支 ${candidate.name}")
                        }
                    }
                }
            }
        } }, confirmButton = { TextButton(onClick = { showBranches = false }) { Text("关闭") } })
    branches.firstOrNull { it.id == renameBranchId }?.let { candidate ->
        var name by rememberSaveable(candidate.id) { mutableStateOf(candidate.name) }
        AlertDialog(onDismissRequest = { renameBranchId = null }, title = { Text("重命名分支") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("分支名称") }, singleLine = true,
                isError = name.trim().length > 80) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && name.trim().length <= 80, onClick = {
                    viewModel.renameBranch(worldId, candidate.id, name)
                    renameBranchId = null
                }) { Text("保存") }
            }, dismissButton = { TextButton(onClick = { renameBranchId = null }) { Text("取消") } })
    }
}

@Composable
private fun OverviewIconButton(immersive: Boolean, onClick: () -> Unit, enabled: Boolean = true, icon: @Composable () -> Unit) {
    if (immersive) {
        val colors = MaterialTheme.colorScheme
        FilledTonalIconButton(onClick, Modifier.size(48.dp), enabled, shape = MaterialTheme.shapes.medium,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.surface, contentColor = colors.onSurface), content = icon)
    } else IconButton(onClick = onClick, enabled = enabled, content = icon)
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun HubTab(world: WorldEntity?, story: StorySnapshot, moduleCount: Int,
    importedCard: Boolean, immersive: Boolean, openings: List<CardOpening>, selectedOpening: Int,
    onSelectOpening: (Int) -> Unit, onMemory: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var rulesExpanded by rememberSaveable(world?.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(20.dp, 4.dp, 20.dp, 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (world == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else {
                item { TierHighlightedText(world.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
                    color = if (immersive) TideCoverText else colors.onBackground) }
                item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorldStat("剧情人物", story.people.size, TideAccent.MINT, Modifier.weight(1f))
                    WorldStat("已知地点", story.locations.size, TideAccent.BLUE, Modifier.weight(1f))
                    WorldStat("世界模块", moduleCount, TideAccent.APRICOT, Modifier.weight(1f))
                } }
                if (openings.isNotEmpty()) item("greetings") {
                    WorldGreetingCard(openings, selectedOpening, onSelectOpening)
                }
                if (world.description.isNotBlank()) item {
                    val background = remember(world.description, importedCard) {
                        if (importedCard) CardWorldRepository.overviewText(world.description)
                        else NativeWorldOpening.background(world.description)
                    }
                    if (background.isNotBlank()) {
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface) {
                            androidx.compose.foundation.text.selection.SelectionContainer(Modifier.padding(16.dp)) {
                                TierHighlightedText(background, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                if (world.rules.isNotBlank()) item {
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant)) {
                        Column {
                            TextButton(onClick = { rulesExpanded = !rulesExpanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                                contentPadding = PaddingValues(horizontal = 16.dp)) {
                                Text(if (rulesExpanded) "收起世界规则" else "查看世界规则", Modifier.weight(1f))
                                Icon(if (rulesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                            }
                            androidx.compose.animation.AnimatedVisibility(rulesExpanded) {
                                androidx.compose.foundation.text.selection.SelectionContainer(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                                    TierHighlightedText(world.rules, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
                if (story.chronicles.isNotEmpty() || story.facts.isNotEmpty()) item {
                    FilledTonalButton(onClick = onMemory, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.HistoryEdu, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${story.chronicles.size} 条事件 · ${story.facts.size} 项事实")
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldStat(label: String, value: Int, accent: TideAccent, modifier: Modifier) {
    val colors = tideAccent(accent)
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = colors.surface, contentColor = colors.text) {
        Column(Modifier.heightIn(min = 82.dp).padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ModulesTab(installed: List<com.aitavern.world.data.entity.WorldModuleEntity>, onAdd: () -> Unit,
                       onToggle: (String, Boolean) -> Unit, onUninstall: (String) -> Unit, onShop: () -> Unit, onInventory: () -> Unit,
                       onGameplay: (String) -> Unit, capability: (com.aitavern.world.data.entity.WorldModuleEntity) -> PlayableModule) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { SubpagePanel(TideAccent.APRICOT) {
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("选择模块")
            }
        } }
        if (installed.isEmpty()) item { SubpagePanel(TideAccent.APRICOT) {
            StoryEmptyState(AppIcons.Modules, "玩法可以慢慢增加", "先从故事开始，需要时再为世界加入模块。")
        } }
        items(installed, key = { it.id }) { instance ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(capability(instance).icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(capability(instance).title, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (instance.isEnabled) "已启用" else "已停用", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(instance.isEnabled, { onToggle(instance.id, instance.isEnabled) })
                    }
                    Row {
                        TextButton(enabled = instance.isEnabled, onClick = {
                            when (val selected = capability(instance)) {
                                PlayableModule.SHOP -> onShop()
                                PlayableModule.INVENTORY -> onInventory()
                                else -> onGameplay(selected.type)
                            }
                        }) { Text("打开${capability(instance).title}") }
                        TextButton(onClick = { onUninstall(instance.id) }) { Text("卸载模块", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

