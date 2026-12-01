package com.aitavern.world.presentation.ui.world

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.presentation.ui.common.*
import com.aitavern.world.presentation.viewmodel.WorldViewModel
import com.aitavern.world.presentation.viewmodel.LibraryViewModel
import com.aitavern.world.presentation.viewmodel.LibraryImportKind
import com.aitavern.world.presentation.viewmodel.TagViewModel
import com.aitavern.world.presentation.ui.library.CardWorldImportDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldListScreen(
    viewModel: WorldViewModel = hiltViewModel(), onWorldClick: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onCreateWorld: () -> Unit, onNavigateToChat: (String, String) -> Unit
) {
    val tagModel: com.aitavern.world.presentation.viewmodel.TagViewModel = hiltViewModel()
    val tagCatalog by tagModel.catalog.collectAsState()
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val worlds by viewModel.worlds.collectAsState()
    val loading by viewModel.isLoading.collectAsState()
    val covers by viewModel.worldCovers.collectAsState()
    val savingCover by viewModel.savingCover.collectAsState()
    val coverFeedback by viewModel.coverFeedback.collectAsState()
    var coverTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val worldId = coverTarget
        coverTarget = null
        if (uri != null && worldId != null) viewModel.setWorldCover(worldId, uri)
    }
    fun chooseCover(world: WorldEntity) {
        coverTarget = world.id
        try { imagePicker.launch(arrayOf("image/*")) }
        catch (e: Exception) { coverTarget = null; viewModel.error.value = "无法打开图片选择器：${e.message}" }
    }

    var query by rememberSaveable { mutableStateOf("") }
    
    var worldToDelete by remember { mutableStateOf<WorldEntity?>(null) }
    val visible = remember(worlds, query, selectedTag, tagCatalog) { worlds.filter { tagCatalog.matches("WORLD", it.id, selectedTag) && (query.isBlank() ||
        it.name.contains(query.trim(), true) || it.description.contains(query.trim(), true)) } }
    val error by viewModel.error.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val imports: LibraryViewModel = hiltViewModel()
    val importBusy by imports.busy.collectAsState()
    val importStatus by imports.status.collectAsState()
    val importCard = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { imports.readImport(it, LibraryImportKind.CARD) }
    }
    CardWorldImportDialog(imports, onNavigateToChat)
    LaunchedEffect(importStatus) { importStatus?.let { snackbar.showSnackbar(it); imports.status.value = null } }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); viewModel.error.value = null } }
    LaunchedEffect(coverFeedback) { coverFeedback?.let { snackbar.showSnackbar(it); viewModel.coverFeedback.value = null } }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) },
        topBar = { CompactToolbar(title = "世界", tideHeading = true) {
            IconButton(onClick = { importCard.launch(arrayOf("image/png", "application/json", "text/plain", "application/octet-stream")) },
                enabled = !importBusy) {
                if (importBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.FileDownload, "导入角色卡")
            }
            IconButton(onClick = onNavigateToSettings) { Icon(com.aitavern.world.presentation.ui.common.AppIcons.Settings, "设置") }
        } },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 136.dp),
            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (savingCover) item(key = "bookshelf:cover-progress", span = { GridItemSpan(maxLineSpan) }) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("正在保存封面…", style = MaterialTheme.typography.labelMedium)
            }
            if (loading && worlds.isEmpty()) item(key = "bookshelf:loading", span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if (worlds.isEmpty()) item(key = "bookshelf:empty", span = { GridItemSpan(maxLineSpan) }) {
                val create: @Composable () -> Unit = {
                    Button(onClick = onCreateWorld) { Text("前往工坊创建世界") }
                }
                Column(Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    create()
                }
            } else {
                if (query.isBlank() && selectedTag == null) item(key = "bookshelf:recent", span = { GridItemSpan(maxLineSpan) }) {
                    val world = worlds.first()
                    val resume = {
                        viewModel.getActiveBranchForWorld(world.id) { branch ->
                            if (branch != null) onNavigateToChat(world.id, branch.id) else onWorldClick(world.id)
                        }
                    }
                    ResumeWorld(world, covers[world.id], resume)
                }
                item(key = "bookshelf:search", span = { GridItemSpan(maxLineSpan) }) { ShelfSearch(query, { query = it }, "搜索世界") }
                item(key = "bookshelf:tags", span = { GridItemSpan(maxLineSpan) }) { TagFilters(com.aitavern.world.data.entity.TagScope.WORLD, selectedTag, { selectedTag = it }, tagModel, iconManager = true) }
                if (visible.isEmpty()) item(key = "bookshelf:no-results", span = { GridItemSpan(maxLineSpan) }) {
                    StoryEmptyState(Icons.Default.Search, "没有找到这个世界", "试试其他名称，或清除搜索查看全部世界。") {
                        TextButton(onClick = { query = "" }) { Text("查看全部") }
                    }
                }
                items(visible, key = { it.id }) { world ->
                    WorldCard(world, covers[world.id], !savingCover, tagCatalog.tags("WORLD", world.id), tagModel, { chooseCover(world) },
                        { viewModel.removeWorldCover(world.id) }, { onWorldClick(world.id) }, { worldToDelete = world })
                }
            }
        }
        }
    }
    worldToDelete?.let { world -> AlertDialog(onDismissRequest = { worldToDelete = null },
        title = { Text("删除这个世界？") }, text = { Text("「${world.name}」将被删除。此操作不可撤销。") },
        confirmButton = { TextButton(onClick = { viewModel.deleteWorld(world.id); worldToDelete = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { worldToDelete = null }) { Text("保留世界") } }) }
}

@Composable
private fun ResumeWorld(world: WorldEntity, cover: String?, onResume: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = TideCoverInk, contentColor = TideCoverText, shape = MaterialTheme.shapes.large) {
        Box {
            WorldCoverImage(cover, world.name, Modifier.matchParentSize(), world.id.hashCode())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .35f to TideCoverInk.copy(alpha = .30f), 1f to TideCoverInk,
            )))
            Row(Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                Text(world.name, Modifier.weight(1f).padding(bottom = 6.dp),
                    style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Button(onClick = onResume, modifier = Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = TideCoverAction, contentColor = TideCoverActionInk),
                    contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("继续故事")
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun WorldCard(world: WorldEntity, coverPath: String?, coverEnabled: Boolean, tags: List<String>, tagModel: TagViewModel, onCover: () -> Unit,
                      onRemoveCover: () -> Unit, onClick: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var editTags by remember { mutableStateOf(false) }
    val accents = TideAccent.entries
    val accent = tideAccent(accents[Math.floorMod(world.id.hashCode(), accents.size)])
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "进入世界" },
        colors = CardDefaults.cardColors(containerColor = accent.surface,
            contentColor = accent.text)) {
        Box(Modifier.fillMaxWidth().aspectRatio(.75f)
            .background(accent.surface)) {
            if (coverPath.isNullOrBlank()) AddCoverPlaceholder(Modifier.matchParentSize(), coverEnabled, onCover)
            else ShelfCover(coverPath, world.name, world.id.hashCode(), Modifier.matchParentSize())
        }
        Column(Modifier.padding(start = 10.dp, end = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(world.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Box { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, "${world.name}的更多操作") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("编辑标签") }, onClick = { menu = false; editTags = true })
                        DropdownMenuItem(text = { Text(if (coverPath.isNullOrBlank()) "设置封面" else "更换封面") }, enabled = coverEnabled,
                            onClick = { menu = false; onCover() }, leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) })
                        if (coverPath != null) DropdownMenuItem(text = { Text("移除封面") }, enabled = coverEnabled,
                            onClick = { menu = false; onRemoveCover() }, leadingIcon = { Icon(Icons.Outlined.HideImage, null) })
                        DropdownMenuItem(text = { Text("删除世界") },
                        onClick = { menu = false; onDelete() }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }) }
                }
            }
            if (tags.isNotEmpty()) Box(Modifier.padding(end = 8.dp, bottom = 8.dp)) { TagChips(tags) }
        }
    }
    if (editTags) TagDialog(tagModel, com.aitavern.world.data.entity.TagScope.WORLD, world.id) { editTags = false }
}

@Composable
fun WorldEditorDialog(world: WorldEntity? = null, saving: Boolean = false, onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by rememberSaveable(world?.id) { mutableStateOf(world?.name.orEmpty()) }
    var description by rememberSaveable(world?.id) { mutableStateOf(world?.description.orEmpty()) }
    var rules by rememberSaveable(world?.id) { mutableStateOf(world?.rules.orEmpty()) }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text(if (world == null) "开启一个新世界" else "编辑世界设定") }, text = {
        androidx.compose.foundation.rememberScrollState().let { scroll ->
            Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (world == null) "先有世界，再有故事。背景与规则可留空，从第一个行动开始。" else "背景与规则会用于后续剧情，已有聊天记录会保留。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it }, enabled = !saving, label = { Text("世界名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, enabled = !saving, label = { Text("背景设定（可选）") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(rules, { rules = it }, enabled = !saving, label = { Text("世界规则（可选）") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            }
        }
    }, confirmButton = { Button(onClick = { onCreate(name, description, rules) }, enabled = name.isNotBlank() && !saving) { Text(if (saving) "正在保存…" else if (world == null) "创建世界" else "保存设定") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") } })
}


