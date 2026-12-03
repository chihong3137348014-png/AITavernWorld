package com.aitavern.world.presentation.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.domain.model.TierAppearance
import com.aitavern.world.domain.model.TierGlow
import com.aitavern.world.domain.model.TierRule
import com.aitavern.world.domain.model.TierSettings
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.LocalTierRepository
import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import com.aitavern.world.presentation.ui.common.WithTierRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TierHighlightSettingsScreen(onBack: () -> Unit, worldId: String? = null) {
    val repository = LocalTierRepository.current ?: return
    val values by repository.settings.collectAsState()
    val global = repository.global(values)
    val savedOverride = worldId?.let { repository.override(values, it) }
    val original = if (worldId == null) global else savedOverride
    var useGlobal by remember(worldId) { mutableStateOf(worldId != null && savedOverride == null) }
    var draft by remember(worldId) { mutableStateOf(original ?: global) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val value = draft.takeUnless { useGlobal }
    val changed = value != original
    fun close() {
        if (saving) return
        if (changed) discard = true else onBack()
    }
    fun replace(index: Int, rule: TierRule) {
        draft = draft.copy(rules = draft.rules.toMutableList().apply { if (index < 0) add(rule) else set(index, rule) })
    }
    fun move(from: Int, to: Int) {
        draft = draft.copy(rules = draft.rules.toMutableList().apply { add(to, removeAt(from)) })
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = { SubpageToolbar(title = { Text(if (worldId == null) "品阶高亮" else "本世界的品阶高亮") },
                accent = TideAccent.LILAC, navigationIcon = { IconButton(onClick = ::close) { Icon(AppIcons.Back, "返回") } }) },
            bottomBar = { Surface {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(onClick = {
                        saving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { repository.save(worldId, value) }
                                onBack()
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { error = failure.message ?: "品阶高亮保存失败" }
                            finally { saving = false }
                        }
                    }, enabled = changed && !saving, modifier = Modifier.fillMaxWidth()) {
                        Text(if (saving) "正在保存…" else "保存")
                    }
                }
            } },
        ) { padding ->
            val displayed = if (useGlobal) global else draft
            val canEdit = !useGlobal && !saving
            WithTierRules(displayed.copy(motion = displayed.motion && (worldId == null || global.motion))) {
                LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (worldId != null) item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("使用全局规则", style = MaterialTheme.typography.titleSmall)
                                Text("关闭后可为当前世界单独调整。", style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(useGlobal, { useGlobal = it }, enabled = !saving,
                                modifier = Modifier.semantics { contentDescription = "使用全局规则" })
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("播放品阶动效", style = MaterialTheme.typography.titleSmall)
                                if (worldId != null && !global.motion) Text("全局动效已关闭。", style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(displayed.motion && (worldId == null || global.motion), { draft = draft.copy(motion = it) },
                                enabled = canEdit && (worldId == null || global.motion),
                                modifier = Modifier.semantics { contentDescription = "播放品阶动效" })
                        }
                    }
                    item {
                        Text("例如「【传说】破晓圣剑」或 <tier level=\"传说\">破晓圣剑</tier>。规则重叠时优先使用靠前的一条。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    itemsIndexed(displayed.rules) { index, rule ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        TierHighlightedText(rule.keywords.joinToString("、"), tier = rule.keywords.first(),
                                            style = MaterialTheme.typography.titleMedium)
                                        Text(rule.appearance.glow.label, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(rule.enabled, { replace(index, rule.copy(enabled = it)) }, enabled = canEdit,
                                        modifier = Modifier.semantics { contentDescription = "启用${rule.keywords.first()}规则" })
                                }
                                if (canEdit) Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editing = index }) { Text("编辑") }
                                    IconButton(onClick = { move(index, index - 1) }, enabled = index > 0) {
                                        Icon(Icons.Default.KeyboardArrowUp, "${rule.keywords.first()}上移")
                                    }
                                    IconButton(onClick = { move(index, index + 1) }, enabled = index < draft.rules.lastIndex) {
                                        Icon(Icons.Default.KeyboardArrowDown, "${rule.keywords.first()}下移")
                                    }
                                }
                            }
                        }
                    }
                    if (canEdit) item {
                        TextButton(onClick = { editing = -1 }, enabled = draft.rules.size < 24) { Text("添加品阶规则") }
                    }
                }
            }
        }
    }
    editing?.let { index ->
        TierRuleEditor(draft.rules.getOrNull(index), onDismiss = { editing = null }, onSave = { rule ->
            replace(index, rule)
            editing = null
        }, onDelete = {
            draft = draft.copy(rules = draft.rules.filterIndexed { position, _ -> position != index })
            editing = null
        })
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("放弃品阶规则的修改？") },
        confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TierRuleEditor(rule: TierRule?, onDismiss: () -> Unit, onSave: (TierRule) -> Unit, onDelete: () -> Unit) {
    var keywords by remember { mutableStateOf(rule?.keywords?.joinToString("、").orEmpty()) }
    var prefix by remember { mutableStateOf(rule?.prefix.orEmpty()) }
    var pattern by remember { mutableStateOf(rule?.pattern.orEmpty()) }
    var color by remember { mutableStateOf(rule?.appearance?.color.orEmpty()) }
    var gradient by remember { mutableStateOf(rule?.appearance?.gradient?.joinToString(", ").orEmpty()) }
    var glow by remember { mutableStateOf(rule?.appearance?.glow ?: TierGlow.NONE) }
    var error by remember { mutableStateOf<String?>(null) }
    fun list(value: String) = value.split(',', '，', '、').map(String::trim).filter(String::isNotBlank).distinct()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (rule == null) "添加品阶规则" else "编辑品阶规则") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(keywords, { keywords = it }, label = { Text("关键词（用逗号或顿号分隔）") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(prefix, { prefix = it }, label = { Text("自定义前缀（可选）") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pattern, { pattern = it }, label = { Text("正则（可选）") },
                supportingText = { Text("整个匹配都会变色。例：[★]\\p{L}{1,16}") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(color, { color = it }, label = { Text("文字颜色（例如 #B58CFA）") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(gradient, { gradient = it }, label = { Text("渐变色（用逗号分隔）") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("光效", style = MaterialTheme.typography.titleSmall)
            TierGlow.entries.chunked(3).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { item -> FilterChip(glow == item, { glow = item }, label = { Text(item.label) }) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (rule != null) TextButton(onClick = onDelete) { Text("删除这条规则", color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = {
        val changed = TierRule(list(keywords), TierAppearance(color.trim().ifBlank { null }, list(gradient), glow),
            pattern.trim(), prefix.trim(), rule?.enabled ?: true)
        try { changed.validate(); onSave(changed) }
        catch (invalid: IllegalArgumentException) { error = invalid.message }
    }) { Text("确定") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
