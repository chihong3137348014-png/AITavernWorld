package com.aitavern.world.presentation.ui.library

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.SubpagePanel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.domain.engine.worldbook.WorldbookTemplates
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.WorldbookReaderViewModel
import com.aitavern.world.presentation.viewmodel.WorldbookTemplateViewModel
import kotlinx.serialization.json.*

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun WorldbookReaderScreen(onBack: () -> Unit, onCreateWorld: () -> Unit,
    onOpenBuiltIn: (String) -> Unit, onOpenSavedBook: (String, String) -> Unit,
    onOpenEntry: (String) -> Unit, onBookSettings: (String) -> Unit,
    model: WorldbookReaderViewModel = hiltViewModel()) {
    val state by model.state.collectAsState()
    val worlds by model.worlds.collectAsState()
    val saving by model.saving.collectAsState()
    val feedback by model.feedback.collectAsState()
    val templateModel: WorldbookTemplateViewModel = hiltViewModel()
    var previewEntry by remember { mutableStateOf<WorldbookEntryEntity?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var chooseWorld by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(feedback) { feedback?.let { model.feedback.value = null; snackbar.showSnackbar(it) } }
    val isWorldIndex = !model.isBuiltIn && model.bookId.isBlank()
    val bookIds = remember(state.books) { state.books.associate { it.id to Json.decodeFromString<List<String>>(it.entryIds).toSet() } }
    val ownedIds = remember(bookIds) { bookIds.values.flatten().toSet() }
    val listEntries = if (isWorldIndex) state.entries.filterNot { it.id in ownedIds } else state.entries
    val visible = remember(listEntries, query) {
        val text = query.trim()
        listEntries.filter { text.isEmpty() || it.name.contains(text, true) || it.content.contains(text, true) }
    }
    val visibleBooks = if (isWorldIndex) state.books.filter { book -> query.isBlank() || book.name.contains(query.trim(), true) ||
        state.entries.any { it.id in bookIds.getValue(book.id) && (it.name.contains(query.trim(), true) || it.content.contains(query.trim(), true)) } } else emptyList()
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.BLUE, title = { Text("世界书") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") }
    }, actions = {
        if (model.bookId.isNotBlank() && state.error == null && !state.loading) {
            IconButton(onClick = { onBookSettings(model.bookId) }) { Icon(AppIcons.Settings, "世界书设置") }
            IconButton(onClick = { onOpenEntry("new") }) { Icon(AppIcons.Add, "新建条目") }
        }
    }) }, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (model.isBuiltIn) Surface(tonalElevation = 2.dp) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp), contentAlignment = Alignment.Center) {
                Button(onClick = { focus.clearFocus(); keyboard?.hide(); chooseWorld = true },
                    enabled = !state.loading && state.error == null && !saving,
                    modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (saving) "正在加入…" else "加入已有世界")
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 840.dp).fillMaxWidth(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { SubpagePanel(TideAccent.BLUE) {
                    Text(state.title, style = MaterialTheme.typography.headlineSmall)
                    Text(if (isWorldIndex) "选择世界书，查看它的条目和默认设置。" else state.subtitle, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!state.loading && state.error == null) Text(if (isWorldIndex) "${state.books.size} 份世界书 · 共 ${state.entries.size} 条设定" else "共 ${state.entries.size} 条 · ${state.entries.count { it.isEnabled }} 条启用",
                        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    if (model.isBuiltIn) Text("点开条目，在独立页面阅读正文和酒馆设置。加入世界后，可以编辑属于该世界的副本。",
                        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } }
                if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { error -> item {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::reload) { Text("重新读取") }
                } }
                if (!state.loading && state.error == null) {
                    if (state.entries.isNotEmpty() || state.books.isNotEmpty()) item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text(if (isWorldIndex) "搜索世界书或独立条目" else "搜索条目名称或内容") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清除搜索") } })
                    }
                    items(visibleBooks, key = { "book-${it.id}" }) { book ->
                        WorldbookPageLink(book.name, "${bookIds.getValue(book.id).size} 条设定 · 打开本书条目与默认规则") { onOpenSavedBook(book.id, book.worldId) }
                    }
                    if (visible.isEmpty() && visibleBooks.isEmpty()) item {
                        Text(if (state.entries.isEmpty()) "这个世界还没有世界书条目。" else "没有找到匹配的条目。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (state.entries.isEmpty() && !model.isBuiltIn) OutlinedButton(onClick = { onOpenBuiltIn(model.targetWorldId) }) {
                            Text("查看迷雾世界书")
                        }
                    }
                    if (isWorldIndex && visible.isNotEmpty()) item { Text("世界独立条目", style = MaterialTheme.typography.titleMedium) }
                    itemsIndexed(visible, key = { _, entry -> entry.id }) { _, entry ->
                        val open = {
                            focus.clearFocus(); keyboard?.hide()
                            val id = if (model.isBuiltIn) Json.parseToJsonElement(entry.metadata!!).jsonObject["st_entry_key"]!!.jsonPrimitive.content else entry.id
                            onOpenEntry(id)
                        }
                        OutlinedCard(onClick = open, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text((state.entries.indexOf(entry) + 1).toString().padStart(2, '0'),
                                        Modifier.padding(end = 14.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                    Text(if (!entry.isEnabled) "已停用" else if (entry.isConstant) "常驻" else "条件触发",
                                        Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (WorldbookTemplates.supports(entry)) {
                                    TextButton(onClick = { previewEntry = entry }) { Text("预览模板结果") }
                                } else Text(entry.content.lineSequence().filter { it.isNotBlank() }.joinToString(" ").trim(),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(if (model.isBuiltIn) "阅读正文与设置  ›" else "编辑正文与设置  ›", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
    previewEntry?.let { entry ->
        val output by produceState<String?>(null, entry) { value = templateModel.preview(entry) }
        AlertDialog(onDismissRequest = { previewEntry = null }, title = { Text(entry.name) }, text = {
            val rendered = output
            if (rendered == null) CircularProgressIndicator()
            else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { Text(rendered) }
        }, confirmButton = { TextButton(onClick = { previewEntry = null }) { Text("关闭") } })
    }
    if (chooseWorld) AlertDialog(onDismissRequest = { if (!saving) chooseWorld = false },
        title = { Text("加入哪个世界？") }, text = {
            if (worlds.isEmpty()) Text("先创建一个世界，再把这份设定加入其中。")
            else LazyColumn { items(worlds.sortedByDescending { it.id == model.targetWorldId }, key = { it.id }) { world ->
                TextButton(enabled = !saving, onClick = {
                    chooseWorld = false; model.attachToWorld(world.id, onOpenSavedBook)
                }, modifier = Modifier.fillMaxWidth()) { Text(world.name, Modifier.weight(1f)) }
            } }
        }, confirmButton = {
            if (worlds.isEmpty()) TextButton(onClick = { chooseWorld = false; onCreateWorld() }) { Text("创建世界") }
        }, dismissButton = { TextButton(onClick = { chooseWorld = false }) { Text("取消") } })
}
