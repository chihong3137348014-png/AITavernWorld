package com.aitavern.world.presentation.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.PresetEntity
import com.aitavern.world.data.importexport.CompatibilityReport
import com.aitavern.world.data.repository.AppOfficialPreset
import com.aitavern.world.data.repository.DuoPreset
import com.aitavern.world.presentation.viewmodel.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetListScreen(onBack: () -> Unit, initialEditId: String = "", managePrompts: Boolean = false,
    library: LibraryViewModel = hiltViewModel(), editor: PresetEditViewModel = hiltViewModel()) {
    val presets by library.presets.collectAsState()
    val saving by library.savingPreset.collectAsState()
    val saveError by library.presetSaveError.collectAsState()
    val status by library.status.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var appliedEdit by rememberSaveable { mutableStateOf(false) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val preset = presets.find { it.id == exportId }; if (uri != null && preset != null) library.export(uri, preset); exportId = null
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(status) { status?.let { library.status.value = null; snackbar.showSnackbar(it) } }
    LaunchedEffect(initialEditId, presets) {
        if (!appliedEdit && initialEditId == "new") {
            editor.open(PresetDraft.blank(), new = true)
            appliedEdit = true
        } else if (!appliedEdit && initialEditId.isNotEmpty()) {
            presets.find { it.id == initialEditId }?.let { editor.open(it); appliedEdit = true }
        } else if (!appliedEdit && managePrompts && editor.draft == null) {
            presets.firstOrNull { it.isDefault }?.let { editor.open(it); appliedEdit = true }
        }
    }
    PresetStyle {
        Scaffold(topBar = { SubpageToolbar(title = { Text(if (managePrompts) "提示词管理" else "预设") }, accent = TideAccent.LILAC,
            navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.Back, if (managePrompts) "返回上一页" else "返回资料库") } }, actions = {
            TextButton(onClick = { appliedEdit = true; editor.open(PresetDraft.blank(), new = true) }) {
                Icon(AppIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("新建")
            }
        }) }, snackbarHost = { SnackbarHost(snackbar) }, containerColor = PresetPaper) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("查找一份预设") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "清除搜索") } },
                    shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = PresetTile, focusedContainerColor = PresetTile,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant)) }
                val matches = presets.filter { it.name.contains(query.trim(), true) }
                val current = if (query.isBlank()) matches.firstOrNull { it.isDefault } else null
                if (current != null) {
                    item { PresetCompactRow(current, onEdit = { appliedEdit = true; editor.open(current) }, onDefault = { library.setDefault(current) },
                        onExport = { exportId = current.id; exporter.launch("${current.name}.json") }, highlight = true) }
                }
                val others = matches.filter { it.id != current?.id }
                if (others.isEmpty() && current == null) item { Text(when {
                    query.isNotBlank() -> "没有找到这份预设，试试其他名称。"
                    else -> "还没有预设。"
                }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(others, key = { it.id }) { preset -> PresetCompactRow(preset,
                    onEdit = { appliedEdit = true; editor.open(preset) }, onDefault = { library.setDefault(preset) },
                    onExport = { exportId = preset.id; exporter.launch("${preset.name}.json") }) }
            }
        }
        editor.draft?.let { draft -> PromptEditor(draft.original, { editor.close() }, saving = saving, error = saveError, model = editor,
            managePrompts = managePrompts,
            onSave = { value, done -> library.savePreset(value, isNew = editor.isNew, onSaved = done) }) }
    }
}

@Composable
internal fun PresetCompactRow(preset: PresetEntity, onEdit: () -> Unit, onDefault: () -> Unit, onExport: () -> Unit,
    highlight: Boolean = false, onDelete: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > .5f
    val background = if (highlight) (if (light) colors.primary else colors.primaryContainer) else colors.surface
    val ink = if (highlight) (if (light) colors.onPrimary else colors.onPrimaryContainer) else colors.onSurface
    val muted = if (highlight) ink.copy(alpha = .78f) else colors.onSurfaceVariant
    Surface(onClick = onEdit, shape = RoundedCornerShape(16.dp), color = background,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(if (highlight) colors.tertiaryContainer else colors.primaryContainer))
            Column(Modifier.weight(1f).padding(start = 18.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(AppIcons.Preset, null, Modifier.size(20.dp), tint = muted)
                    val label = when {
                        highlight -> "当前使用"
                        preset.isBuiltIn -> "内置预设"
                        else -> "本机预设"
                    }
                    Text(label, style = MaterialTheme.typography.labelMedium, color = muted)
                    if (preset.isDefault && !highlight) PresetBadge("使用中", colors.primary)
                }
                Text(preset.name, Modifier.padding(top = 14.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = ink)
                com.aitavern.world.presentation.ui.common.ItemTags("PRESET", preset.id)
                val model = preset.model?.takeIf(String::isNotBlank)?.let { "$it · " }.orEmpty()
                Text("${model}上下文 ${preset.totalTokenBudget} · 温度 ${preset.temperature}", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            Box(Modifier.padding(top = 10.dp, end = 4.dp)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreHoriz, "${preset.name}的更多操作", tint = muted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("编辑预设") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("设为默认") }, enabled = !preset.isDefault, onClick = { menu = false; onDefault() })
                    DropdownMenuItem(text = { Text("导出预设") }, onClick = { menu = false; onExport() })
                    DropdownMenuItem(text = { Text("兼容说明") }, onClick = { menu = false; notes = true })
                    if (!preset.isBuiltIn && onDelete != null)
                        DropdownMenuItem(text = { Text("删除预设") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
    if (notes) {
    val warnings = remember(preset.sourceJson, preset.promptOrder) { preset.sourceJson?.let { CompatibilityReport.preset(it, preset.promptOrder) }.orEmpty() }
    AlertDialog(onDismissRequest = { notes = false }, title = { Text("预设说明") },
        text = { LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(preset.name) }
            if (preset.id == AppOfficialPreset.ID) item { Text("应用官方预设 · 原件署名泉此方") }
            if (preset.id == DuoPreset.ID) preset.description?.let { description -> item { Text(description) } }
            item { Text("上下文 ${preset.totalTokenBudget} · 回复 ${preset.maxTokens}") }
            if (warnings.isEmpty()) item { Text("未发现已知的未支持配置；实际模型输出仍需运行验证。") }
            items(warnings) { Text(it) }
        } }, confirmButton = { TextButton(onClick = { notes = false }) { Text("关闭") } })
    }
}

@Composable private fun PresetBadge(text: String, color: Color) {
    Text(text, Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = .12f)).padding(horizontal = 7.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = color)
}
