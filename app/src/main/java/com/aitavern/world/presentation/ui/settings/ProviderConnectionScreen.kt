package com.aitavern.world.presentation.ui.settings

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.SubpagePanel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.data.entity.AIProviderEntity
import com.aitavern.world.presentation.viewmodel.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderConnectionScreen(
    connection: ProviderConnection,
    existing: AIProviderEntity?,
    onSave: suspend (AIProviderEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val state by connection.state.collectAsState()
    val draft = state.draft
    var templateMenu by remember { mutableStateOf(false) }
    var modelPicker by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val initial = remember { draft }
    val leave = { if (!state.saving) { if (draft != initial) confirmLeave = true else onDismiss() } }
    Dialog(onDismissRequest = leave, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)) {
        BackHandler { leave() }
        Scaffold(
            topBar = { SubpageToolbar(accent = TideAccent.BLUE, title = { Text(if (existing == null) "添加连接" else "编辑连接") }, navigationIcon = {
                IconButton(onClick = leave, enabled = !state.saving) { Icon(Icons.Default.ArrowBack, "返回设置") }
            }) },
            bottomBar = {
                Surface(tonalElevation = 2.dp) {
                    Button(onClick = { connection.save(existing, onSave, onDismiss) }, enabled = state.canSave,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 50.dp)) {
                        if (state.saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text("保存连接")
                    }
                }
            }, modifier = Modifier.imePadding()
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SubpagePanel(TideAccent.BLUE, title = "服务连接") {
                Text("拉取服务当前提供的模型，选择后供剧情或模块使用。此步骤只读取模型列表。", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                ExposedDropdownMenuBox(expanded = templateMenu, onExpandedChange = { if (!state.saving) templateMenu = !templateMenu }) {
                    val template = ConnectionTemplate.entries.firstOrNull { it.type == draft.type && it.baseUrl.trimEnd('/') == draft.baseUrl.trimEnd('/') }
                    OutlinedTextField(value = template?.label ?: when (draft.type) { "GEMINI" -> "Gemini"; "ANTHROPIC" -> "Claude"; else -> "自定义兼容接口" },
                        onValueChange = {}, readOnly = true, label = { Text("服务类型") }, enabled = !state.saving,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(templateMenu) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded = templateMenu, onDismissRequest = { templateMenu = false }) {
                        ConnectionTemplate.entries.forEach { template -> DropdownMenuItem(text = { Text(template.label) }, onClick = {
                            connection.chooseTemplate(template); templateMenu = false; showKey = false
                        }) }
                    }
                }
                OutlinedTextField(value = draft.name, onValueChange = { value -> connection.edit { it.copy(name = value) } },
                    label = { Text("连接名称") }, singleLine = true, enabled = !state.saving, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = draft.baseUrl, onValueChange = { value -> connection.edit { it.copy(baseUrl = value) } },
                    label = { Text("接口基础地址") }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true,
                    enabled = !state.saving, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = draft.apiKey, onValueChange = { value -> connection.edit { it.copy(apiKey = value) } },
                    label = { Text("API 密钥") }, singleLine = true, enabled = !state.saving,
                    keyboardOptions = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Password),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { showKey = !showKey }) {
                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (showKey) "隐藏密钥" else "显示密钥")
                    } }, modifier = Modifier.fillMaxWidth())
                }
                SubpagePanel(TideAccent.MINT, title = "模型与用途") {
                OutlinedButton(onClick = connection::fetch, enabled = !state.fetching && !state.saving && draft.apiKey.isNotBlank() && draft.baseUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    if (state.fetching) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                    else { Icon(Icons.Default.Sync, null); Spacer(Modifier.width(8.dp)) }
                    Text(if (state.fetching) "正在拉取模型…" else if (state.verified) "重新拉取模型" else "连接并拉取模型")
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                if (state.verified) {
                    Text("已获取 ${state.models.size} 个模型", color = MaterialTheme.colorScheme.primary)
                    OutlinedCard(onClick = { modelPicker = true }, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("默认模型", style = MaterialTheme.typography.labelMedium)
                                Text(draft.model.ifBlank { "请选择模型" }, style = MaterialTheme.typography.titleMedium)
                            }
                            Icon(Icons.Default.ChevronRight, "选择模型")
                        }
                    }
                } else Text("修改接口、类型或密钥后，需要重新拉取模型。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.asMain, onCheckedChange = { value -> connection.edit { it.copy(asMain = value) } }, enabled = !state.saving)
                    Text("用于主 AI 剧情", Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.asSub, onCheckedChange = { value -> connection.edit { it.copy(asSub = value) } }, enabled = !state.saving)
                    Text("用于共用副 AI", Modifier.weight(1f))
                }
                }
            }
        }
        if (modelPicker && state.verified) {
            var query by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { modelPicker = false }, title = { Text("选择模型") }, text = {
                Column {
                    OutlinedTextField(query, { query = it }, label = { Text("搜索模型") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val filtered = state.models.filter { it.contains(query, ignoreCase = true) }
                    if (filtered.isEmpty()) Text("没有匹配的模型", Modifier.padding(vertical = 20.dp))
                    // Reset lazy slots on a changed filter, including their accessibility nodes.
                    key(query) { LazyColumn(Modifier.heightIn(max = 350.dp)) {
                        items(filtered, key = { it }) { model ->
                            Row(Modifier.fillMaxWidth().clickable {
                                connection.edit { it.copy(model = model) }; modelPicker = false
                            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = draft.model == model, onClick = null)
                                Spacer(Modifier.width(12.dp)); Text(model, Modifier.padding(vertical = 12.dp))
                            }
                        }
                    } }
                }
            }, confirmButton = { TextButton(onClick = { modelPicker = false }) { Text("返回") } })
        }
        if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, title = { Text("放弃未保存的连接？") },
            text = { Text("这些修改还没有保存。") }, confirmButton = { TextButton(onClick = onDismiss) { Text("放弃修改") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("继续编辑") } })
    }
}
