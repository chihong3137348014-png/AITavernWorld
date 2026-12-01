package com.aitavern.world.presentation.ui.chat

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.repository.DuoPanel
import com.aitavern.world.data.repository.DuoControls
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DuoControlDialog(controls: DuoControls, enabled: Boolean, onMode: (String) -> Unit,
    onPanel: (DuoPanel, Boolean) -> Unit, onPreset: () -> Unit, onConnections: () -> Unit, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, title = { Text("双人成行控制台") },
        text = {
            Column(Modifier.heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("模型提示词模式", style = MaterialTheme.typography.titleSmall)
                Text("这些按钮切换原预设中的提示词组合。模型连接单独配置。", style = MaterialTheme.typography.bodySmall)
                controls.modes.forEach { mode ->
                    FilterChip(selected = controls.selectedMode == mode.key, onClick = { onMode(mode.key) },
                        enabled = enabled, label = { Text(mode.label) })
                }
                Divider()
                Text("聊天面板", style = MaterialTheme.typography.titleSmall)
                DuoPanel.entries.forEach { panel ->
                    controls.displayRules.firstOrNull { it.id == panel.ruleId }?.let { rule ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(panel.label, modifier = Modifier.weight(1f))
                            Switch(checked = !rule.disabled, onCheckedChange = { onPanel(panel, it) }, enabled = enabled)
                        }
                    }
                }
                Text("推演内容同时遵循阅读设置里的隐藏规则。", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onPreset, enabled = enabled) { Text("编辑预设提示词") }
                TextButton(onClick = onConnections, enabled = enabled) { Text("管理模型连接") }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("关闭控制台") } })
}

@Composable
internal fun DuoPanelView(part: ReplyPart.Duo, onChoice: ((String) -> Unit)?) {
    val compact = part.panel == DuoPanel.TIME || part.panel == DuoPanel.CHOICES
    var expanded by remember(part) { mutableStateOf(compact) }
    var player by remember(part) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = if (compact) colors.secondaryContainer else colors.surfaceVariant) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (compact) Text(part.panel.label, style = MaterialTheme.typography.titleSmall)
            else TextButton(onClick = { expanded = !expanded }) {
                Text("${part.panel.label} · ${if (expanded) "收起" else "展开"}")
            }
            if (expanded) {
                if (part.fields.isEmpty()) Text("这段格式未完整匹配，可查看原始回复。", style = MaterialTheme.typography.bodySmall)
                for ((label, value) in part.fields) {
                    if (part.panel == DuoPanel.CHOICES && onChoice != null) {
                        OutlinedButton(onClick = { onChoice(value) }, modifier = Modifier.fillMaxWidth()) {
                            Text("$label · $value", modifier = Modifier.fillMaxWidth())
                        }
                    } else {
                        if (label.isNotBlank()) Text(label, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                if (part.panel == DuoPanel.MUSIC && part.fields.any { it.first == "曲目" }) {
                    TextButton(onClick = { player = true }) { Text("打开播放器") }
                }
            }
        }
    }
    if (player) DuoMusicDialog(part.fields.first { it.first == "曲目" }.second) { player = false }
}

@Composable
private fun DuoMusicDialog(track: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val url = remember(track) { track.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() } }
    var request by remember(track) { mutableStateOf(false) }
    var status by remember(track) { mutableStateOf("") }
    if (request && url != null) DisposableEffect(url) {
        val media = MediaPlayer()
        var disposed = false
        try {
            media.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA).build())
            media.setOnPreparedListener {
                if (!disposed) {
                    it.start()
                    status = "正在播放"
                }
            }
            media.setOnCompletionListener { status = "播放结束"; request = false }
            media.setOnErrorListener { _, _, _ -> status = "这个音频地址暂时无法播放"; request = false; true }
            media.setDataSource(url.toString())
            status = "正在打开音频…"
            media.prepareAsync()
        } catch (_: Exception) {
            status = "这个音频地址暂时无法播放"
            request = false
        }
        onDispose { disposed = true; media.release() }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("双人成行 · 播放器") },
        text = { Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(track)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            if (url == null) Text("这条消息提供的是曲名，可在浏览器搜索。", style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = {
            TextButton(onClick = {
                if (url != null) {
                    request = !request
                    if (!request) status = "已停止"
                } else try {
                    context.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, track.take(200)))
                } catch (_: ActivityNotFoundException) {
                    status = "本机没有可处理网页搜索的应用"
                }
            }) { Text(if (url == null) "搜索曲目" else if (request) "停止" else "播放") }
        }, dismissButton = { TextButton(onClick = onClose) { Text("关闭") } })
}
