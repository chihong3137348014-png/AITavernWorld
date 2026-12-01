package com.aitavern.world.presentation.ui.workshop

import com.aitavern.world.presentation.ui.common.CompactToolbar
import com.aitavern.world.presentation.ui.common.TideTonalField
import com.aitavern.world.presentation.ui.common.tidePrimaryButtonColors
import com.aitavern.world.presentation.ui.common.tideTonalButtonColors
import androidx.compose.ui.graphics.Color
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.SubpagePanel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.model.CharacterProfile
import com.aitavern.world.domain.model.WorkshopDraft
import com.aitavern.world.domain.model.WorkshopWorldbookEntry
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.world.PersonGenerationPicker
import com.aitavern.world.presentation.viewmodel.WorkshopCreationViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkshopCreateScreen(onBack: () -> Unit, onSettings: () -> Unit, onOpen: (String, String) -> Unit,
    model: WorkshopCreationViewModel = hiltViewModel()) {
    val draft by model.draft.collectAsState(); val loading by model.loading.collectAsState()
    val busy by model.busy.collectAsState(); val error by model.error.collectAsState()
    val feedback by model.feedback.collectAsState()
    val personGenerationSettings by model.personGenerationSettings.collectAsState()
    val worldbooks by model.worldbooks.collectAsState()
    val isWorldbook = draft.kind == WorkshopDraft.WORLDBOOK
    val title = when (draft.kind) {
        "WORLD" -> "构思世界"
        "CHARACTER" -> "塑造角色卡"
        WorkshopDraft.WORLDBOOK -> "生成世界书"
        else -> "设计模块"
    }
    val editable = !busy && !loading && draft.savedId == null
    val workshopAccent = TideAccent.MINT
    var chooseType by remember { mutableStateOf(false) }
    var chooseBook by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selectedBook = worldbooks.find { it.id == draft.worldbookId }
    val leave = { model.leave(onBack) }
    BackHandler(enabled = isWorldbook, onBack = leave)
    Scaffold(topBar = { CompactToolbar(title = title, containerColor = Color.Transparent, navigation = {
        IconButton(onClick = leave) { Icon(AppIcons.Back, "返回工坊") }
    }) { IconButton(onClick = onSettings) { Icon(AppIcons.Settings, "设置副 AI") } } }, bottomBar = {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (draft.savedId != null) {
                    Button(onClick = { onOpen(draft.kind, draft.savedId!!) }, colors = tidePrimaryButtonColors(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (isWorldbook) "打开已保存的世界书" else "打开已保存的作品")
                    }
                    TextButton(onClick = model::clearDraft, enabled = !loading) { Text("开启新草稿") }
                } else if (busy) FilledTonalButton(colors = tideTonalButtonColors(), onClick = model::cancel, modifier = Modifier.fillMaxWidth()) { Text("停止 · 保留当前草稿") }
                else {
                    if (isWorldbook && draft.worldbookEntries.isNotEmpty() && !loading) {
                        draft.worldbookSaveProblem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    Button(onClick = model::save, enabled = !loading && draft.canSave, colors = tidePrimaryButtonColors(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (isWorldbook) "保存到资料库" else "保存作品")
                    }
                    if (draft.hasContent) TextButton(onClick = { confirmDelete = true }, enabled = !loading) {
                        Text("删除草稿", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }) { padding -> Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (isWorldbook) {
            WorkshopWorldbookForm(draft, editable, loading, busy, model::change, { model.improve() })
        } else {
            SubpagePanel(workshopAccent, title = "副 AI · X", outlined = false) {
                Text("先说想法，让 X 补全；也可以随时手动修改。草稿保存在本机，保存作品后才会进入你的资料。")
                if (loading || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                TideTonalField(draft.idea, { value -> model.change { it.copy(idea = value) } }, label = { Text("我的想法") },
                    placeholder = { Text("我想要一个怎样的世界、人物或功能？") }, minLines = 3, maxLines = 7,
                    enabled = editable, modifier = Modifier.fillMaxWidth())
            }
            if (draft.kind == "MODULE") {
                FilledTonalButton(colors = tideTonalButtonColors(), onClick = { chooseType = true }, enabled = editable, modifier = Modifier.fillMaxWidth()) {
                    Text("功能基础：${WorkshopDraft.MODULE_TYPES[draft.moduleType]}")
                }
                Text("选定一种已有功能，X 会围绕它完善用途和规则。每个世界同一功能启用一个版本。需要新页面或新操作的想法会保留在待完善说明中。", style = MaterialTheme.typography.bodySmall)
            }
            if (draft.name.isNotBlank()) TideTonalField(feedback, { model.feedback.value = it }, label = { Text("补充意见") },
                minLines = 2, maxLines = 4, enabled = editable, modifier = Modifier.fillMaxWidth())
            if (draft.kind == "CHARACTER" && draft.savedId == null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("世界书参考（可选）", style = MaterialTheme.typography.titleSmall)
                    FilledTonalButton(colors = tideTonalButtonColors(), onClick = { chooseBook = true }, enabled = editable,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(selectedBook?.name ?: if (draft.worldbookId == null) "选择世界书" else "重新选择世界书")
                    }
                    Text(if (draft.worldbookId != null && selectedBook == null && !loading)
                        "这份世界书已不可用，请重新选择。"
                        else "也可以只选世界书来生成。长世界书会选取部分启用的条目作为参考。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                key(draft.id) {
                    PersonGenerationPicker(personGenerationSettings, busy = !editable, error = null,
                        loadError = model.personGenerationLoadError, onGenerate = model::improve,
                        onUpdate = { change, onDone -> model.updatePersonGeneration(change, onDone) },
                        forWorkshop = true, canGenerate = if (draft.worldbookId == null) draft.idea.isNotBlank() else selectedBook != null)
                }
            } else if (draft.kind != "CHARACTER") {
                Button(onClick = { model.improve() }, colors = tidePrimaryButtonColors(), enabled = editable && draft.idea.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (draft.name.isBlank()) "让 X 完善想法" else "按补充意见继续完善")
                }
            }
            if (draft.savedId != null) Text("作品已保存。继续创作请开启新草稿。", color = MaterialTheme.colorScheme.primary)
            if (draft.name.isNotBlank() || draft.description.isNotBlank()) {
                Divider(); Text("创作草稿 · 可直接修改", style = MaterialTheme.typography.titleMedium)
                TideTonalField(draft.name, { value -> model.change { it.copy(name = value) } }, label = { Text("名称") }, enabled = editable, modifier = Modifier.fillMaxWidth())
                TideTonalField(draft.description, { value -> model.change { it.copy(description = value) } }, label = { Text(if (draft.kind == "MODULE") "用途与操作" else "设定正文") }, minLines = 5, maxLines = 16, enabled = editable, modifier = Modifier.fillMaxWidth())
                TideTonalField(draft.rules, { value -> model.change { it.copy(rules = value) } }, label = { Text(if (draft.kind == "MODULE") "剧情配合规则" else "规则与要求") }, minLines = 3, maxLines = 10, enabled = editable, modifier = Modifier.fillMaxWidth())
                if (draft.kind == "CHARACTER") {
                    CharacterProfile.labels(draft.profile).forEach { (key, label) ->
                        TideTonalField(draft.profile[key].orEmpty(), { value -> model.change { it.copy(profile = it.profile + (key to value)) } },
                            label = { Text(label) }, minLines = 2, maxLines = 6, enabled = editable, modifier = Modifier.fillMaxWidth())
                    }
                    TideTonalField(draft.personality, { value -> model.change { it.copy(personality = value) } }, label = { Text("性格") }, minLines = 3, enabled = editable, modifier = Modifier.fillMaxWidth())
                    TideTonalField(draft.scenario, { value -> model.change { it.copy(scenario = value) } }, label = { Text("背景与关系") }, minLines = 3, enabled = editable, modifier = Modifier.fillMaxWidth())
                }
                if (draft.kind != "MODULE") TideTonalField(draft.opening, { value -> model.change { it.copy(opening = value) } }, label = { Text("开场") }, minLines = 4, maxLines = 12, enabled = editable, modifier = Modifier.fillMaxWidth())
                if (draft.limitations.isNotBlank()) Text("待完善说明：${draft.limitations}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } }
    if (chooseBook) AlertDialog(
        onDismissRequest = { chooseBook = false },
        title = { Text("选择世界书") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    TextButton(onClick = {
                        model.change { it.copy(worldbookId = null) }
                        chooseBook = false
                    }) { Text("不使用世界书") }
                }
                if (worldbooks.isEmpty()) item { Text("资料库还没有世界书。") }
                items(worldbooks.size, key = { worldbooks[it].id }) { index ->
                    val book = worldbooks[index]
                    FilledTonalButton(colors = tideTonalButtonColors(), onClick = {
                        model.change { it.copy(worldbookId = book.id) }
                        chooseBook = false
                    }, modifier = Modifier.fillMaxWidth()) { Text(book.name) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { chooseBook = false }) { Text("关闭") } }
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("删除这份创作草稿？") },
        text = { Text("本次想法和生成内容会清空，已保存的作品和生成方案会保留。") },
        confirmButton = { TextButton(onClick = {
            confirmDelete = false
            model.clearDraft()
        }) { Text("确认删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
    )
    if (chooseType) AlertDialog(onDismissRequest = { chooseType = false }, title = { Text("选择模块功能") }, text = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { WorkshopDraft.MODULE_TYPES.forEach { (type, name) ->
            FilterChip(selected = draft.moduleType == type, onClick = { model.change { it.copy(moduleType = type) }; chooseType = false }, label = { Text(name) })
        } }
    }, confirmButton = { TextButton(onClick = { chooseType = false }) { Text("关闭") } })
}

@Composable
private fun WorkshopWorldbookForm(draft: WorkshopDraft, editable: Boolean, loading: Boolean, busy: Boolean,
    change: ((WorkshopDraft) -> WorkshopDraft) -> Unit, onGenerate: () -> Unit) {
    val entries = draft.worldbookEntries
    val hasEntries = entries.isNotEmpty()
    if (loading || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (draft.savedId != null) {
        Text("已存入资料库。可在资料库的世界书列表中选择使用世界。", color = MaterialTheme.colorScheme.primary)
    }
    TideTonalField(draft.idea, { value -> change { it.copy(idea = value) } },
        label = { Text("世界书构想或素材") },
        placeholder = { Text("例如：根据这段港城设定，写出地点、阵营和潮汐规则") },
        supportingText = { Text(if (draft.idea.length > 24000) "请缩短到 24000 字以内。"
            else "生成时，副 AI 会读取这里的内容和下面的草稿。") },
        isError = draft.idea.length > 24000,
        minLines = 3, maxLines = 7, enabled = editable, modifier = Modifier.fillMaxWidth())
    if (hasEntries && draft.savedId == null) {
        TideTonalField(draft.worldbookFeedback, { value -> change { it.copy(worldbookFeedback = value) } },
            label = { Text("补充意见") }, placeholder = { Text("例如：补充潮汐的时间，保留其他设定") },
            supportingText = { Text(if (draft.worldbookFeedback.length > 6000) "请缩短到 6000 字以内。"
                else "生成成功后会更新下方整份草稿，保存前可以再改。") },
            isError = draft.worldbookFeedback.length > 6000,
            minLines = 2, maxLines = 4, enabled = editable, modifier = Modifier.fillMaxWidth())
    }
    if (draft.savedId == null) {
        val canGenerate = (draft.idea.isNotBlank() || hasEntries && draft.worldbookFeedback.isNotBlank()) &&
            draft.idea.length <= 24000 && draft.worldbookFeedback.length <= 6000
        Button(onClick = onGenerate, colors = tidePrimaryButtonColors(), enabled = editable && canGenerate, modifier = Modifier.fillMaxWidth()) {
            Text(when {
                !hasEntries -> "让 X 生成条目"
                draft.worldbookFeedback.isNotBlank() -> "按补充意见完善"
                else -> "重新生成草稿"
            })
        }
    }
    Divider()
    TideTonalField(draft.name, { value -> change { it.copy(name = value) } },
        label = { Text("世界书名称") }, singleLine = true, enabled = editable, modifier = Modifier.fillMaxWidth())
    Text("世界书条目（${entries.size}/${WorkshopDraft.MAX_WORLDBOOK_ENTRIES}）", style = MaterialTheme.typography.titleMedium)
    entries.forEachIndexed { index, entry ->
        key(entry.id) {
            fun update(update: (WorkshopWorldbookEntry) -> WorkshopWorldbookEntry) = change { current ->
                current.copy(worldbookEntries = current.worldbookEntries.map { if (it.id == entry.id) update(it) else it })
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("条目 ${index + 1}", style = MaterialTheme.typography.titleSmall)
                    TideTonalField(entry.title, { value -> update { it.copy(title = value) } },
                        label = { Text("条目名称") }, singleLine = true, enabled = editable, modifier = Modifier.fillMaxWidth())
                    TideTonalField(entry.content, { value -> update { it.copy(content = value) } },
                        label = { Text("条目正文") }, minLines = 3, maxLines = 8, enabled = editable, modifier = Modifier.fillMaxWidth())
                    TideTonalField(entry.keywordText, { value -> update { it.copy(keywordText = value) } },
                        label = { Text("触发关键词") }, supportingText = { Text("用逗号分开。聊天提到任一个时，这条设定可供 AI 读取。") },
                        maxLines = 3, enabled = editable, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = entry.alwaysActive, enabled = editable, role = Role.Switch,
                        onValueChange = { value -> update { it.copy(alwaysActive = value) } },
                    ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("始终生效", modifier = Modifier.weight(1f))
                        Switch(checked = entry.alwaysActive, onCheckedChange = null, enabled = editable)
                    }
                    if (draft.savedId == null) TextButton(onClick = {
                        change { current -> current.copy(worldbookEntries = current.worldbookEntries.filterNot { it.id == entry.id }) }
                    }, enabled = editable, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) { Text("移除条目") }
                }
            }
        }
    }
    if (draft.savedId == null && entries.size < WorkshopDraft.MAX_WORLDBOOK_ENTRIES) {
        FilledTonalButton(colors = tideTonalButtonColors(), onClick = { change { it.copy(worldbookEntries = it.worldbookEntries + WorkshopWorldbookEntry()) } },
            enabled = editable, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("手动添加条目") }
    }
}
