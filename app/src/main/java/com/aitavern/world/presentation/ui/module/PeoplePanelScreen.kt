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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.viewmodel.PeoplePanelViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import com.aitavern.world.presentation.ui.common.tierCardBorder
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeoplePanelScreen(onBack: () -> Unit, onOpen: (String, String, String) -> Unit,
    model: PeoplePanelViewModel = hiltViewModel()) {
    val state by model.state.collectAsState()
    val fields by model.fields.collectAsState()
    val locks by model.locks.collectAsState()
    val loading by model.loading.collectAsState()
    val saving by model.saving.collectAsState()
    val dirty by model.dirty.collectAsState()
    val error by model.error.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var newField by rememberSaveable { mutableStateOf("") }
    val person = state.people[model.personId]
    val story by model.story.collectAsState()
    // A secondary model can independently name a character. A display name alone is not an identity.
    val live = person != null && person.id != "player" && person.settingsHash == state.settingsHash &&
        story.people[person.id]?.name == person.name
    val tracked = if (live) story.relations.trackedFields(model.personId) else emptySet()
    val editing = model.mode == "edit"
    fun back() { if (!saving) { if (dirty) discard = true else onBack() } }
    androidx.activity.compose.BackHandler { back() }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.LILAC, title = { TierHighlightedText(if (editing) "编辑人物资料" else person?.name ?: "人物探视") },
        navigationIcon = { IconButton(onClick = { back() }, enabled = !saving) { Icon(AppIcons.Back, "返回") } },
        actions = { if (person != null && !editing && person.settingsHash == state.settingsHash)
            TextButton(onClick = { onOpen(person.id, state.branchId, "edit") }) { Text("编辑") } }) },
        bottomBar = { if (editing && fields.isNotEmpty()) Surface {
            Column(Modifier.navigationBarsPadding().imePadding().padding(20.dp)) {
                Button(onClick = { model.save(onBack) }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (saving) "正在保存…" else "保存资料")
                }
            }
        } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error)
                if (!editing) TextButton(onClick = model::load) { Text("重新读取") } } }
            if (!loading && !state.enabled) item { Text("此世界尚未启用人物探视，请在模块库添加。") }
            if (!loading && state.enabled) {
                if (!editing) item {
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(state.status, style = MaterialTheme.typography.titleMedium)
                            if (state.location.isNotBlank()) Text("当前地点 · ${state.location}")
                            if (state.storyTime.isNotBlank()) Text("剧情时间 · ${state.storyTime}")
                            state.detail?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (state.status != "已更新") TextButton(onClick = model::refresh) { Text("更新 / 重试") }
                        }
                    }
                }
                if (model.personId.isBlank()) {
                    item { TabRow(tab) { listOf("附近人物", "已遇人物", "我").forEachIndexed { index, title ->
                        Tab(tab == index, { tab = index }, text = { Text(title) })
                    } } }
                    item { OutlinedTextField(query, { query = it }, label = { Text("搜索人物") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    val people = when (tab) {
                        0 -> state.nearby.mapNotNull { state.people[it] }
                        1 -> state.people.values.filter { it.id != "player" }
                        else -> listOfNotNull(state.people["player"])
                    }.filter { query.isBlank() || it.name.contains(query, true) }
                    if (people.isEmpty()) item { Text(if (query.isNotBlank()) "没有找到这个人物" else "暂时没有已更新的资料。继续剧情后副 AI 会更新，也可以点击上方重试。") }
                    items(people, key = { it.id }) { row -> OutlinedCard(onClick = { onOpen(row.id, state.branchId, "") }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TierHighlightedText(row.name, style = MaterialTheme.typography.titleMedium)
                            TierHighlightedText("${row.fields["种族"].orEmpty()} · ${row.fields["年龄"].orEmpty()}")
                            Text("最后记录地点 · ${row.location}", style = MaterialTheme.typography.bodySmall)
                            if (row.settingsHash != state.settingsHash) Text("旧记录 · 待新设定核对", color = MaterialTheme.colorScheme.primary)
                            Text("查看人物面板", color = MaterialTheme.colorScheme.primary)
                        }
                    } }
                } else if (person == null) item { Text("此人物当前没有有效资料。剧情被重写或世界设定更新后，可能需要重新核对。") }
                else {
                    if (!editing) item {
                        if (person.settingsHash != state.settingsHash) Text("以下是旧设定下的最后记录，尚未按新设定核对，不代表当前属性。后续剧情重新涉及此人物时会更新。",
                            color = MaterialTheme.colorScheme.primary)
                        Text("最后记录 · ${person.location} · ${person.storyTime}")
                        Text("更新时间 · ${DateFormat.getDateTimeInstance().format(Date(person.updatedAt))}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (editing) item { Text("锁定可防止副 AI 日常改动；世界书或世界设定变化时，以新设定为准。未锁定的手动资料可由后续剧情更新。") }
                    if (live && !editing && tracked.isNotEmpty()) item {
                        com.aitavern.world.presentation.ui.common.RelationshipProfile(story.relations, model.personId)
                    }
                    items((if (editing) fields else person.fields.filterKeys { it !in tracked }).entries.toList(), key = { it.key }) { field ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (editing) {
                                OutlinedTextField(field.value, { model.edit(field.key, it) }, label = { Text(field.key) },
                                    enabled = !saving, modifier = Modifier.fillMaxWidth(), minLines = if (field.key in listOf("记忆", "关系网")) 3 else 1)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(field.key in locks, { model.lock(field.key, it) }, enabled = !saving,
                                        modifier = Modifier.semantics { contentDescription = "锁定${field.key}" })
                                    Text("锁定${field.key}", Modifier.padding(start = 10.dp))
                                }
                            } else {
                                OutlinedCard(Modifier.fillMaxWidth(), border = tierCardBorder(field.value, field.value)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(field.key + if (field.key in person.locked) " · 已锁定" else if (field.key in person.supplemented) " · AI补全" else "",
                                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                                        TierHighlightedText(field.value.ifBlank { "未记录" }, tier = field.value, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }
                    }
                    if (editing) item {
                        OutlinedTextField(newField, { newField = it }, label = { Text("新增属性名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { if (model.addField(newField)) newField = "" }, enabled = !saving && newField.trim().isNotEmpty()) { Text("添加属性") }
                    }
                }
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("资料尚未保存") }, text = { Text("离开将放弃本次修改。") },
        confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
}
