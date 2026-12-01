package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aitavern.world.data.repository.AtlasFaction
import com.aitavern.world.data.repository.AtlasKinds
import com.aitavern.world.data.repository.AtlasRecord
import com.aitavern.world.data.repository.AtlasStanding
import com.aitavern.world.domain.model.StoryLocation
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.AtlasViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtlasScreen(onBack: () -> Unit, onOpen: (String, String) -> Unit, model: AtlasViewModel = hiltViewModel(),
    onBindGallery: (String) -> Unit = {}) {
    val records by model.records.collectAsState()
    val note by model.note.collectAsState()
    val savedNote by model.savedNote.collectAsState()
    val loading by model.loading.collectAsState()
    val saving by model.saving.collectAsState()
    val error by model.error.collectAsState()
    val feedback by model.feedback.collectAsState()
    val branch by model.branch.collectAsState()
    val branchName by model.branchName.collectAsState()
    val locations by model.locations.collectAsState()
    val factions by model.factions.collectAsState()
    val factionError by model.factionError.collectAsState()
    val map = model.kind == AtlasKinds.PLACES
    val faction = model.kind == AtlasKinds.FACTIONS
    var query by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var referenceTab by rememberSaveable { mutableStateOf(false) }
    var editingFaction by rememberSaveable { mutableStateOf<String?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && model.recordId.isBlank() && (map || faction)) model.load()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun back() { if (!saving) { if (note != savedNote) discard = true else onBack() } }
    androidx.activity.compose.BackHandler { back() }
    val record = records.find { it.id == model.recordId }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        feedback?.let { message ->
            snack.showSnackbar(message)
            if (model.feedback.value == message) model.feedback.value = null
        }
    }
    Scaffold(topBar = { SubpageToolbar(accent = if (model.kind == AtlasKinds.FACTIONS) TideAccent.LILAC else TideAccent.BLUE, title = { Text(record?.title ?: AtlasKinds.names[model.kind].orEmpty()) }, navigationIcon = {
        IconButton(onClick = { back() }, enabled = !saving) { Icon(AppIcons.Back, "返回") }
    }) }, snackbarHost = { SnackbarHost(snack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 800.dp).fillMaxSize(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error)
                    if (record == null) TextButton(onClick = { model.load() }) { Text("重试") } } }
                if (!loading && record == null && model.recordId.isBlank()) {
                    if (branch.isNotBlank()) {
                        item {
                            if (map) TabRow(if (referenceTab) 1 else 0) {
                                Tab(!referenceTab, { referenceTab = false; query = "" }, text = { Text("本存档地图") })
                                Tab(referenceTab, { referenceTab = true; query = "" }, text = { Text("设定资料") })
                            }
                            if (faction || map && !referenceTab) Text("当前存档 · $branchName",
                                Modifier.padding(top = if (map) 16.dp else 0.dp), style = MaterialTheme.typography.titleMedium)
                            if (!map && !faction) Text("世界设定资料", style = MaterialTheme.typography.headlineSmall)
                        }
                        if (faction && error == null) item {
                            Button(onClick = { model.factionError.value = null; editingFaction = "" }) { Text("登记阵营") }
                        }
                        item { OutlinedTextField(query, { query = it }, label = { Text(when {
                            map && !referenceTab -> "搜索地点"
                            faction -> "搜索阵营、关系或近况"
                            else -> "搜索名称或内容"
                        }) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    }
                    val term = query.trim()
                    val storyIds = locations.keys.mapTo(HashSet(), model::placeId)
                    if (map && !referenceTab) {
                        val outline = mapOutline(locations).filter { (place, _) ->
                            term.isEmpty() || place.name.orEmpty().contains(term, true) ||
                                place.description.orEmpty().contains(term, true)
                        }
                        if (error == null && outline.isEmpty()) item { Text(if (term.isEmpty())
                            "还没有剧情地点。可以在世界档案的「地点」手动添加，也可以打开「设定资料」。"
                            else "没有找到地点，试试别的关键词。") }
                        items(outline, key = { it.place.key }) { (place, depth) ->
                            val parent = locations[place.parentKey]?.name
                            val row = AtlasRecord(model.placeId(place.key), model.kind, place.name.orEmpty(),
                                place.description.orEmpty(), "当前存档剧情")
                            AtlasCard(row, parent?.let { "所属 · $it" },
                                Modifier.padding(start = if (term.isEmpty()) (depth.coerceAtMost(3) * 12).dp else 0.dp)) {
                                onOpen(row.id, branch)
                            }
                        }
                    } else {
                        val filtered = records.filter { it.id !in storyIds && (term.isEmpty() ||
                            it.title.contains(term, true) || it.text.contains(term, true) ||
                            factions[it.id]?.let { status ->
                                status.standing.label.contains(term, true) || status.recent.contains(term, true)
                            } == true) }
                        if (error == null && filtered.isEmpty()) item { Text(when {
                            term.isNotEmpty() -> "没有找到匹配的资料。"
                            faction -> "这个存档还没有阵营。点「登记阵营」添加第一条。"
                            else -> "这个世界还没有此类设定资料。可以在世界书里查阅已有设定。"
                        }) }
                        items(filtered, key = { it.id }) { row ->
                            val status = factions[row.id]
                            AtlasCard(row, if (faction) "与玩家关系 · ${(status?.standing ?: AtlasStanding.UNKNOWN).label}" else null,
                                extra = status?.recent.orEmpty()) { onOpen(row.id, branch) }
                        }
                    }
                }
                if (!loading && record != null) {
                    if (map) item { TextButton(onClick = { onBindGallery(record.id) }) { Text("关联图库素材") } }
                    if (faction) item {
                        val status = factions[record.id]
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("当前存档 · $branchName", style = MaterialTheme.typography.labelLarge)
                                Text("与玩家关系 · ${(status?.standing ?: AtlasStanding.UNKNOWN).label}",
                                    style = MaterialTheme.typography.titleMedium)
                                status?.recent?.takeIf(String::isNotBlank)?.let { Text(it) }
                                OutlinedButton(onClick = { model.factionError.value = null; editingFaction = record.id },
                                    enabled = !saving && error == null) {
                                    Text("编辑阵营记录")
                                }
                            }
                        }
                    }
                    if (record.text.isNotBlank()) item { Text(record.text, style = MaterialTheme.typography.bodyLarge) }
                    items(record.fields.entries.toList(), key = { it.key }) { field ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(field.key, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            Text(field.value, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    item { Text("资料依据 · ${record.source}", style = MaterialTheme.typography.bodySmall)
                        if (!map && !faction) Text("精选非露骨改编；静态资料不等于已遇人物、已学能力或已完成事件。", style = MaterialTheme.typography.bodySmall) }
                    item { OutlinedTextField(note, { model.note.value = it }, label = { Text("当前存档笔记") },
                        supportingText = { Text("手动记录，不会自动改变物品、能力或任务结果。") },
                        enabled = !saving, minLines = 4, modifier = Modifier.fillMaxWidth()) }
                    item { Button(onClick = model::saveNote, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text(if (saving) "正在保存…" else "保存笔记") } }
                }
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("笔记尚未保存") },
        text = { Text("离开后会丢失本次修改。") },
        confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })

    editingFaction?.let { editId ->
        val id = editId.takeIf(String::isNotEmpty)
        val row = records.find { it.id == id }
        if (id == null || row != null) FactionEditor(
            initial = factions[id] ?: AtlasFaction(name = row?.title.orEmpty()),
            existing = id != null,
            fixedName = row != null && !row.id.startsWith("local-faction:"),
            saving = saving,
            error = factionError,
            onCancel = { editingFaction = null },
            onSave = { model.saveFaction(id, it) { editingFaction = null } }
        )
    }
}

private data class MapRow(val place: StoryLocation, val depth: Int)

private fun mapOutline(locations: Map<String, StoryLocation>): List<MapRow> {
    val children = locations.values.groupBy { it.parentKey }
    val remaining = ArrayDeque(children[null].orEmpty().asReversed().map { MapRow(it, 0) })
    return buildList {
        while (remaining.isNotEmpty()) {
            val row = remaining.removeLast()
            add(row)
            children[row.place.key].orEmpty().asReversed().forEach {
                remaining.addLast(MapRow(it, row.depth + 1))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtlasCard(
    row: AtlasRecord,
    caption: String?,
    modifier: Modifier = Modifier,
    extra: String = "",
    onOpen: () -> Unit
) {
    OutlinedCard(onClick = onOpen, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium)
            caption?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
            val summary = extra.ifBlank { row.text }
            if (summary.isNotBlank()) Text(summary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FactionEditor(
    initial: AtlasFaction,
    existing: Boolean,
    fixedName: Boolean,
    saving: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onSave: (AtlasFaction) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var recent by rememberSaveable { mutableStateOf(initial.recent) }
    var standing by rememberSaveable { mutableStateOf(initial.standing.name) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!saving) onCancel() },
        title = { Text(if (existing) "编辑阵营记录" else "登记阵营") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (fixedName) Text(initial.name, style = MaterialTheme.typography.titleMedium)
                else OutlinedTextField(name, { name = it }, label = { Text("阵营名称") },
                    singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick = { picking = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text("与玩家关系 · ${AtlasStanding.valueOf(standing).label}")
                    }
                    DropdownMenu(picking, { picking = false }) {
                        AtlasStanding.entries.forEach { choice ->
                            DropdownMenuItem(text = { Text(choice.label) }, onClick = { standing = choice.name; picking = false })
                        }
                    }
                }
                OutlinedTextField(recent, { recent = it }, label = { Text("近况（选填）") },
                    enabled = !saving, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(
            onClick = { onSave(AtlasFaction(name, AtlasStanding.valueOf(standing), recent)) },
            enabled = !saving && (fixedName || name.isNotBlank())) { Text(if (saving) "正在保存…" else "保存阵营") } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !saving) { Text("取消") } })
}
