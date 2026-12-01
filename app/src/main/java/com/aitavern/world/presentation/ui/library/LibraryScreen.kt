package com.aitavern.world.presentation.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.importexport.CompatibilityReport
import com.aitavern.world.presentation.viewmodel.LibraryViewModel
import com.aitavern.world.presentation.viewmodel.LibraryImportKind
import com.aitavern.world.presentation.ui.common.CompactToolbar
import com.aitavern.world.presentation.ui.common.ShelfTabs
import com.aitavern.world.presentation.ui.common.ShelfSearch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(onCreatePerson: () -> Unit, onSettings: () -> Unit, onPresets: (String) -> Unit,
                  onReadWorldbook: (String, String) -> Unit,
                  viewModel: LibraryViewModel = hiltViewModel(), initialTab: Int = -1, onManageBook: (String) -> Unit = {}, onCharacterClick: (String) -> Unit = {},
                  onOpenCardWorld: (String, String) -> Unit = { _, _ -> },
                  onCreateWorldbook: () -> Unit = {}) {
    val tagModel: com.aitavern.world.presentation.viewmodel.TagViewModel = hiltViewModel()
    val tagCatalog by tagModel.catalog.collectAsState()
    var presetTag by rememberSaveable { mutableStateOf<String?>(null) }
    var bookTag by rememberSaveable { mutableStateOf<String?>(null) }
    val presets by viewModel.presets.collectAsState()
    val books by viewModel.books.collectAsState()
    val attachments by viewModel.attachments.collectAsState()
    var deleting by remember { mutableStateOf<WorldbookDocumentEntity?>(null) }
    var deletingPreset by remember { mutableStateOf<PresetEntity?>(null) }
    val worlds by viewModel.worlds.collectAsState()
    val preview by viewModel.preview.collectAsState()
    val status by viewModel.status.collectAsState()
    val busy by viewModel.busy.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(initialTab.takeIf { it in 0..3 } ?: 0) }
    var appliedInitialTab by rememberSaveable { mutableIntStateOf(initialTab) }
    LaunchedEffect(initialTab) {
        if (initialTab in 0..3 && initialTab != appliedInitialTab) tab = initialTab
        appliedInitialTab = initialTab
    }
    var query by rememberSaveable { mutableStateOf("") }
    CardWorldImportDialog(viewModel, onOpenCardWorld)
    val matchingPresets = remember(presets, query, presetTag, tagCatalog) { presets.filter { tagCatalog.matches("PRESET", it.id, presetTag) && it.name.contains(query.trim(), true) } }
    val matchingBooks = remember(books, query, bookTag, tagCatalog) { books.filter { tagCatalog.matches("BOOK", it.id, bookTag) && it.name.contains(query.trim(), true) } }
    var worldId by remember { mutableStateOf<String?>(null) }
    var exportPreset by remember { mutableStateOf<PresetEntity?>(null) }
    var exportBook by remember { mutableStateOf<WorldbookDocumentEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var actions by remember { mutableStateOf(false) }
    var importKind by rememberSaveable { mutableStateOf<LibraryImportKind?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.readImport(it, importKind) }
        importKind = null
    }
    fun importFile(kind: LibraryImportKind) {
        importKind = kind
        picker.launch(if (kind == LibraryImportKind.CARD) arrayOf("image/png", "application/json", "text/plain", "application/octet-stream")
            else arrayOf("application/json", "text/plain", "application/octet-stream"))
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { viewModel.export(it, exportPreset, exportBook) }
        exportPreset = null; exportBook = null
    }
    LaunchedEffect(status) { status?.let { snackbar.showSnackbar(it); viewModel.status.value = null } }
    LaunchedEffect(preview) { worldId = null }
    Scaffold(topBar = { CompactToolbar(title = "资料库", tideHeading = true) {
        Box {
            if (tab < 3) IconButton(onClick = { actions = true }, enabled = !busy) { Icon(Icons.Default.Add, "导入或新建资料") }
            DropdownMenu(actions, { actions = false }) {
                DropdownMenuItem(text = { Text("导入预设") }, onClick = { actions = false; importFile(LibraryImportKind.PRESET) })
                DropdownMenuItem(text = { Text("导入世界书") }, onClick = { actions = false; importFile(LibraryImportKind.WORLDBOOK) })
                DropdownMenuItem(text = { Text("导入角色卡") }, onClick = { actions = false; importFile(LibraryImportKind.CARD) })
                Divider()
                when (tab) {
                    0 -> DropdownMenuItem(text = { Text("新建预设") }, onClick = { actions = false; onPresets("new") })
                    1 -> DropdownMenuItem(text = { Text("新建世界书") }, onClick = { actions = false; onCreateWorldbook() })
                    2 -> DropdownMenuItem(text = { Text("新建人物") }, onClick = { actions = false; onCreatePerson() })
                }
            }
        }
        IconButton(onClick = onSettings) { Icon(com.aitavern.world.presentation.ui.common.AppIcons.Settings, "连接与设置") }
    } },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ShelfTabs(listOf("预设", "世界书", "人物", "图库"), tab.coerceAtMost(3)) { tab = it; query = "" }
            if (tab >= 3) LibraryGallery(worlds)
            else if (tab == 2) com.aitavern.world.presentation.ui.character.CharacterListScreen(
                onNavigateBack = {}, onCharacterClick = onCharacterClick, onCreatePerson = onCreatePerson, embedded = true)
            else LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { ShelfSearch(query, { query = it }, "按名称查找资料") }
                item {
                    if (tab == 0) com.aitavern.world.presentation.ui.common.TagFilters(TagScope.PRESET, presetTag, { presetTag = it }, tagModel)
                    else com.aitavern.world.presentation.ui.common.TagFilters(TagScope.WORLDBOOK, bookTag, { bookTag = it }, tagModel)
                }
                when (tab) {
                    0 -> {
                        if (matchingPresets.isEmpty()) item { Text(if (query.isBlank()) "还没有预设。" else "没有符合搜索的预设。") }
                        items(matchingPresets, key = { it.id }) { preset ->
                            PresetCompactRow(preset, onEdit = { onPresets(preset.id) }, onDefault = { viewModel.setDefault(preset) },
                                onExport = { exportPreset = preset; exportBook = null; exporter.launch("${preset.name}.json") },
                                onDelete = { deletingPreset = preset })
                        }
                    }
                    1 -> {
                        if (matchingBooks.isEmpty()) item { Text(if (query.isBlank()) "还没有世界书，可先导入资料库，再选择使用它的世界。" else "没有符合搜索的世界书。") }
                        items(matchingBooks, key = { it.id }) { book ->
                            val warnings = remember(book.sourceJson) { CompatibilityReport.worldbook(book.sourceJson) }
                            OutlinedCard(onClick = { onReadWorldbook(book.id, book.worldId) }, modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    var menu by remember { mutableStateOf(false) }
                                    val used = attachments.filter { it.id == book.id || it.sourceBookId == book.id }
                                        .mapNotNull { binding -> worlds.firstOrNull { it.id == binding.worldId }?.name }.distinct()
                                    val count = remember(book.entryIds) { runCatching {
                                        kotlinx.serialization.json.Json.parseToJsonElement(book.entryIds) as kotlinx.serialization.json.JsonArray
                                    }.getOrNull()?.size ?: 0 }
                                    Row(Modifier.fillMaxWidth()) {
                                        Text(book.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        Box {
                                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, "${book.name}的更多操作") }
                                            DropdownMenu(menu, { menu = false }) {
                                                DropdownMenuItem(text = { Text("编辑世界书") }, onClick = { menu = false; onReadWorldbook(book.id, book.worldId) })
                                                if (!com.aitavern.world.data.repository.CardWorldBookRepository.isCardBook(book.id) &&
                                                    !com.aitavern.world.data.repository.CardScriptRepository.isRubyBook(book.id))
                                                    DropdownMenuItem(text = { Text("绑定世界") }, onClick = { menu = false; onManageBook(book.id) })
                                                DropdownMenuItem(text = { Text("导出世界书") }, onClick = {
                                                    menu = false; exportBook = book; exportPreset = null; exporter.launch("${book.name}.json")
                                                })
                                                DropdownMenuItem(text = { Text("删除世界书") }, enabled = !busy, onClick = { menu = false; deleting = book })
                                            }
                                        }
                                    }
                                    Text("$count 条 · " + if (used.isEmpty()) "全局资料" else used.joinToString("、", limit = 2, truncated = "等"),
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    val summary = remember(book.sourceJson) { worldBookSummary(book.sourceJson) }
                                    if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    com.aitavern.world.presentation.ui.common.ItemTags("BOOK", book.id, tagModel)
                                    if (warnings.isNotEmpty()) Text("${warnings.size} 项兼容说明，可在条目设置中查看",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deletingPreset?.let { preset ->
        AlertDialog(onDismissRequest = { deletingPreset = null }, title = { Text("删除预设「${preset.name}」？") },
            text = { Text(if (preset.isDefault) "请先将另一份预设设为默认。" else "删除后需重新导入或新建。") },
            confirmButton = { if (!preset.isDefault) TextButton({ viewModel.deletePreset(preset); deletingPreset = null }) { Text("删除预设") } },
            dismissButton = { TextButton({ deletingPreset = null }) { Text("关闭") } })
    }
    deleting?.let { book ->
        val used = attachments.filter { it.id == book.id || it.sourceBookId == book.id }.mapNotNull { row -> worlds.firstOrNull { it.id == row.worldId }?.name }.distinct()
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这份世界书？") },
        text = { Text("将删除「${book.name}」及其条目。" + (if (used.isEmpty()) "" else "会从 ${used.size} 个世界移除：${used.take(3).joinToString("、")}${if (used.size > 3) "等" else ""}。") + "世界与聊天记录保留。此操作不可撤销。") },
        confirmButton = { TextButton(onClick = { deleting = null; viewModel.deleteBook(book) }) { Text("删除世界书") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("保留") } }) }
    preview?.let { candidate ->
        AlertDialog(onDismissRequest = { if (!busy) viewModel.preview.value = null }, title = { Text("导入预览") },
            text = { LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("${candidate.name}\n${if (candidate.isWorldbook) "世界书" else "预设"} · ${candidate.count} 个条目") }
                item { Text("保存原始字段。保存成功不代表全部规则已兼容。") }
                items(candidate.warnings) { Text(it, color = if (it.startsWith("含聊天变量：")) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) }
                if (candidate.isWorldbook) {
                    item { Text("可以只保存到资料库，稍后再选择一个或多个世界。") }
                    item { FilterChip(selected = worldId == null, onClick = { worldId = null }, label = { Text("暂不加入世界") }) }
                    items(worlds, key = { it.id }) { world ->
                        FilterChip(selected = worldId == world.id, onClick = { worldId = world.id }, label = { Text(world.name) })
                    }
                }
            } },
            confirmButton = { Button(onClick = { viewModel.confirmImport(worldId) }, enabled = !busy) { Text("保存资料") } },
            dismissButton = { TextButton(onClick = { viewModel.preview.value = null }, enabled = !busy) { Text("取消") } })
    }
}

private fun worldBookSummary(source: String): String? = runCatching {
    val book = kotlinx.serialization.json.Json.parseToJsonElement(source) as? kotlinx.serialization.json.JsonObject
    val declared = (book?.get("description") as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()?.takeIf(String::isNotBlank)
    val first = (book?.get("entries") as? kotlinx.serialization.json.JsonObject)?.values?.firstOrNull() as? kotlinx.serialization.json.JsonObject
    (declared ?: (first?.get("content") as? kotlinx.serialization.json.JsonPrimitive)?.content)?.trim()?.take(120)?.takeIf(String::isNotBlank)
}.getOrNull()

@Composable
private fun CompatibilityNotes(warnings: List<String>) {
    if (warnings.isEmpty()) return
    var expanded by rememberSaveable(warnings) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Icon(Icons.Default.Info, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
        Text("${warnings.size} 项兼容说明 · ${if (expanded) "收起" else "展开"}")
    }
    if (expanded) Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer) }
        }
    }
}


@Composable
private fun LibraryGallery(worlds: List<WorldEntity>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var worldId by rememberSaveable { mutableStateOf<String?>(null) }
    val world = worlds.find { it.id == worldId } ?: worlds.firstOrNull()
    ShelfTabs(listOf("世界素材", "公共池"), tab.coerceAtMost(1)) { tab = it }
    when {
        tab == 0 -> if (world == null) {
            Text("创建世界后可管理该世界的图片。", Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Box(Modifier.padding(horizontal = 16.dp)) {
                GalleryChoice("当前世界", world.id, worlds.map { it.id to it.name }) { worldId = it }
            }
            key(world.id) { GalleryScreen(world = world.id, embedded = true) }
        }
        else -> key("public-gallery") { GalleryScreen(embedded = true, publicPool = true) }
    }
}
