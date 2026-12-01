package com.aitavern.world.presentation.ui.settings

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.model.*
import com.aitavern.world.presentation.viewmodel.ReplyDisplayViewModel
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyDisplaySettingsScreen(onBack: () -> Unit, viewModel: ReplyDisplayViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsState()
    val loadError by viewModel.loadError.collectAsState()
    var editing by remember { mutableStateOf<ReplyHideRule?>(null) }
    var deleting by remember { mutableStateOf<ReplyHideRule?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    fun save(value: ReplyDisplaySettings, done: () -> Unit = {}) {
        saving = true
        viewModel.save(value) { failure -> saving = false; error = failure; if (failure == null) done() }
    }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(topBar = { SubpageToolbar(accent = TideAccent.LILAC, title = { Text("正文隐藏") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
        }, actions = { TextButton(enabled = !saving && settings.rules.size < 12, onClick = {
            editing = ReplyHideRule(UUID.randomUUID().toString(), "", "", "")
        }) { Text("添加规则") } }) }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { Text("手动添加隐藏规则", style = MaterialTheme.typography.headlineSmall)
                    Text("这里的规则对所有世界的 AI 回复生效，只改变阅读显示。原始回复和发送给 AI 的历史保持原样。", style = MaterialTheme.typography.bodyMedium) }
                if (error != null || loadError != null) item { Text(error ?: loadError.orEmpty(), color = MaterialTheme.colorScheme.error) }
                item { Text("自定义段落", style = MaterialTheme.typography.titleMedium)
                    Text("点「添加规则」，逐条填写你要隐藏的段落的开始和结束标记。", style = MaterialTheme.typography.bodySmall) }
                if (settings.rules.isEmpty()) item { Text("还没有自定义规则", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(settings.rules, key = { it.id }) { rule -> OutlinedCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(rule.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Switch(rule.enabled, { enabled -> save(settings.copy(rules = settings.rules.map { if (it.id == rule.id) it.copy(enabled = enabled) else it })) }, enabled = !saving)
                        }
                        Text("${rule.start} … ${rule.end}", style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(enabled = !saving, onClick = { editing = rule }) { Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)); Text("编辑") }
                            TextButton(enabled = !saving, onClick = { deleting = rule }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                } }
                item { Text("规则从上往下执行。标记按普通文字匹配，不执行 JavaScript 或任意正则代码；导入酒馆的完整正则脚本仍需另行兼容。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        editing?.let { initial -> RuleEditor(initial, settings, saving, error, onDismiss = { editing = null; error = null }, onSave = { rule ->
            val rules = if (settings.rules.any { it.id == rule.id }) settings.rules.map { if (it.id == rule.id) rule else it } else settings.rules + rule
            save(settings.copy(rules = rules)) { editing = null }
        }) }
        deleting?.let { rule -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除隐藏规则？") },
            text = { Text("删除「${rule.name}」后，对应内容会重新显示，原始回复不受影响。") },
            confirmButton = { TextButton(enabled = !saving, onClick = { save(settings.copy(rules = settings.rules.filterNot { it.id == rule.id })) { deleting = null } }) { Text("删除规则") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("保留") } }) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun RuleEditor(initial: ReplyHideRule, settings: ReplyDisplaySettings, saving: Boolean, saveError: String?, onDismiss: () -> Unit, onSave: (ReplyHideRule) -> Unit) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var start by remember(initial.id) { mutableStateOf(initial.start) }
    var end by remember(initial.id) { mutableStateOf(initial.end) }
    var ignoreCase by remember(initial.id) { mutableStateOf(initial.ignoreCase) }
    var sample by remember(initial.id) { mutableStateOf("") }
    var preview by remember { mutableStateOf<ReplyDisplayResult?>(null) }
    val rule = initial.copy(name = name.trim(), start = start, end = end, ignoreCase = ignoreCase)
    val validation = runCatching { rule.validate() }.exceptionOrNull()?.message
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Each Dialog owns its own focus/input service. Do not target the parent dialog.
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        Scaffold(topBar = { SubpageToolbar(accent = TideAccent.LILAC, title = { Text("编辑隐藏规则") }, navigationIcon = {
            IconButton(onClick = onDismiss) { Icon(Icons.Default.ArrowBack, "取消编辑") }
        }, actions = { TextButton(enabled = validation == null && !saving, onClick = { onSave(rule) }) { Text(if (saving) "保存中…" else "保存规则") } }) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it.take(40); preview = null }, label = { Text("规则名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(start, { start = it.take(80); preview = null }, label = { Text("开始标记") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(end, { end = it.take(80); preview = null }, label = { Text("结束标记") }, modifier = Modifier.fillMaxWidth())
                Text("例如开始标记 <思考>，结束标记 </思考>。从开始到结束的整段会收起；缺少结束标记时收起余下内容，原文仍可查看。", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("忽略英文字母大小写", Modifier.weight(1f)); Switch(ignoreCase, { ignoreCase = it; preview = null }) }
                if (validation != null) Text(validation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(sample, { sample = it.take(16000); preview = null }, label = { Text("测试回复（仅在本机预览）") }, minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth())
                OutlinedButton(enabled = validation == null, onClick = {
                    focus.clearFocus(force = true)
                    keyboard?.hide()
                    val rules = if (settings.rules.any { it.id == rule.id }) settings.rules.map { if (it.id == rule.id) rule.copy(enabled = true) else it }
                        else settings.rules + rule.copy(enabled = true)
                    preview = ReplyDisplay.render(sample, settings.copy(rules = rules))
                }) { Text("预览隐藏效果") }
                preview?.let { result -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("隐藏后 · ${result.hiddenSections} 段", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer { Text(result.text.ifBlank { "本段内容已全部隐藏" }) }
                    if (result.unclosed) Text("发现未闭合标记，请检查结束标记。", color = MaterialTheme.colorScheme.error)
                } } }
            }
        }
    }
}
