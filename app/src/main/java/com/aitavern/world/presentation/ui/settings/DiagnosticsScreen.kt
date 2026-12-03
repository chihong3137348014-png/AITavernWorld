package com.aitavern.world.presentation.ui.settings

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.model.DiagnosticEvent
import com.aitavern.world.domain.model.MacroDiagnostics
import com.aitavern.world.presentation.ui.chat.PromptBudgetDialog
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.DiagnosticsViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit, model: DiagnosticsViewModel = hiltViewModel(), onManagePrompts: (() -> Unit)? = null) {
    val events by model.events.collectAsState(); val busy by model.busy.collectAsState()
    val loading by model.loading.collectAsState(); val error by model.storageError.collectAsState(); val status by model.status.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }; var filter by rememberSaveable { mutableStateOf("全部") }
    var clear by rememberSaveable { mutableStateOf(false) }
    var showBudget by rememberSaveable { mutableStateOf(false) }
    val detail = events.firstOrNull { it.id == selected }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(model::export) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(status) { status?.let { model.status.value = null; snackbar.showSnackbar(it) } }
    fun back() { if (selected != null) selected = null else onBack() }
    BackHandler { back() }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.APRICOT, title = { Text(if (detail == null) "错误日志" else "错误详情") }, navigationIcon = {
        IconButton(onClick = { back() }) { Icon(AppIcons.Back, "返回") }
    }, actions = {
        TextButton(enabled = !busy && !loading && events.isNotEmpty() && error == null,
            onClick = { exporter.launch("星梦-错误日志.json") }) { Text("导出日志") }
        TextButton(enabled = !busy && !loading, onClick = { clear = true }) { Text("清空") }
    }) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (loading || busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message -> item { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) } }
            if (detail == null) {
                item { Text("把问题留在这里", style = MaterialTheme.typography.headlineSmall)
                    Text("自动保存最近 200 条，空间不足时移除更早的记录。日志只在本机保存，导出时由你选择位置。", Modifier.padding(top = 8.dp))
                    Text("不收集密钥、连接地址和完整聊天正文。只能收集安装此版本后的错误；打开旧聊天时也会检查最近的宏残留。", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(listOf("全部", "宏", "Ason", "X")) { label ->
                    FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) })
                } } }
                val visible = events.asReversed().filter { filter == "全部" || (filter == "宏" && it.macros.isNotEmpty()) || it.role == filter }
                if (visible.isEmpty() && !loading) item { Text(if (events.isEmpty()) "还没有错误日志" else "这个分类暂时没有记录", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(visible, key = { it.id }) { event -> OutlinedCard(onClick = { selected = event.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${stageLabel(event.stage)}${event.role?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.titleMedium)
                        Text(event.summary); Text("${timeLabel(event.time)} · ${if (event.severity == "WARNING") "提示" else "失败"}", style = MaterialTheme.typography.bodySmall)
                        Text(if (event.macros.isNotEmpty()) "${event.macros.size} 项宏详情  ›" else "查看错误位置  ›", color = MaterialTheme.colorScheme.primary)
                    }
                } }
            } else {
                item { Text(detail.summary, style = MaterialTheme.typography.titleLarge)
                    Text("${timeLabel(detail.time)}\n阶段：${stageLabel(detail.stage)}\n职责：${detail.role ?: "应用"}\n代码：${detail.code}\n编号：${detail.id}", Modifier.padding(top = 12.dp)) }
                if (detail.promptBudget != null) item {
                    OutlinedButton(onClick = { showBudget = true }) { Text("查看提示词预算") }
                }
                detail.macros.forEachIndexed { index, problem -> item(key = "macro-$index") {
                    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(problem.macro, style = MaterialTheme.typography.titleMedium)
                        Text(reasonLabel(problem.reason)); problem.variable?.let { Text("变量：$it") }
                        problem.offset?.let { Text("字符位置：${it + 1}${problem.syntax?.let { type -> " · 语法类型：$type" }.orEmpty()}") }
                        Text("来源：${problem.source}\n条目编号：${problem.sourceId}\n字段：${problem.field}", style = MaterialTheme.typography.bodySmall)
                    } }
                } }
                if (detail.exceptionType != null) item { Text("错误类型：${detail.exceptionType}") }
                if (detail.frames.isNotEmpty()) item { Text("应用内位置", style = MaterialTheme.typography.titleMedium); Text(detail.frames.joinToString("\n"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall) }
                item { Text("应用 ${detail.appVersion} · ${detail.build}\nAndroid API ${detail.androidApi}", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    detail?.promptBudget?.takeIf { showBudget }?.let { budget ->
        PromptBudgetDialog(budget, onManagePrompts = onManagePrompts?.let { open ->
            { showBudget = false; open() }
        }) { showBudget = false }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清空错误日志？") },
        text = { Text("仅清除诊断记录。世界、预设和聊天保留。") }, confirmButton = {
            TextButton(onClick = { clear = false; selected = null; model.clear() }) { Text("清空日志") }
        }, dismissButton = { TextButton(onClick = { clear = false }) { Text("保留") } })
}
private fun timeLabel(time: Long) = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
private fun stageLabel(stage: String) = when (stage) {
    "IMPORT_CHECK" -> "导入检查"; "IMPORT_READ" -> "读取资料"; "CHAT_PREPARE" -> "剧情生成前检查"; "AI_REQUEST" -> "模型请求"
    "CHAT_DISPLAY" -> "聊天显示"; "APP_CRASH" -> "应用异常退出"; else -> stage
}
private fun reasonLabel(reason: String) = when (reason) {
    "UNSET_VARIABLE_EMPTY" -> "变量未赋值，已按酒馆规则展开为空文字。"
    MacroDiagnostics.PRESET_LITERAL_PRESERVED -> "未识别标记已按原文保留，生成可以继续。"
    "VARIABLE_UNAVAILABLE" -> "变量值不可用，可能依赖酒馆历史变量或尚未赋值。"
    "NESTED_MACRO" -> "嵌套宏尚未解析。"; "UNEXPANDED_OUTPUT" -> "正文里仍保留宏原文。"
    else -> "这个宏当前尚未实现。"
}
