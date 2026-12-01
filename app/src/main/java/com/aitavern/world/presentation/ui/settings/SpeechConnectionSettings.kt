package com.aitavern.world.presentation.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.domain.model.MiMoSpeechProtocol
import com.aitavern.world.presentation.viewmodel.DialogueSpeechViewModel

@Composable
internal fun SpeechConnectionEntry(vm: DialogueSpeechViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    var editor by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val configured = remember(revision) { vm.configured() }
    OutlinedCard(Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("语音连接", style = MaterialTheme.typography.titleMedium)
            Text(if (configured) "已配置 · ${vm.endpoint().removePrefix("https://").removeSuffix("/v1")}" else "未配置 · 人物对白朗读",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { editor = true }) { Text(if (configured) "管理语音连接" else "配置语音连接") }
        }
    }
    if (editor) SpeechConnectionSettings(vm) { editor = false; revision++ }
}

/** Shared editor and encrypted storage for Settings > Connections and playback. */
@Composable
internal fun SpeechConnectionSettings(vm: DialogueSpeechViewModel, onClose: () -> Unit) {
    var endpoint by remember { mutableStateOf(vm.endpoint()) }
    var key by remember { mutableStateOf("") }
    val configured = remember { vm.configured() }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("语音连接设置", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text("返回") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("供所有世界的人物对白朗读使用。保存后，剧情里的“人物语音”会读取这里的配置。")
                    Text("服务节点", style = MaterialTheme.typography.titleSmall)
                    MiMoSpeechProtocol.endpoints.forEach { node ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(endpoint == node, role = Role.RadioButton, onClick = { endpoint = node }), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(endpoint == node, onClick = null)
                            Text(node, Modifier.padding(start = 8.dp))
                        }
                    }
                    OutlinedTextField(key, { key = it }, label = { Text(if (configured) "新语音 API Key（留空保留）" else "语音 API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("密钥加密保存在本机。切换节点时需要填写对应的新密钥。", style = MaterialTheme.typography.bodySmall)
                    Text("需要音色设计和音色克隆模型权限。保存配置不会生成语音；点击剧情中的朗读按钮后才发送对白。", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = { vm.saveConnection(endpoint, key); error = vm.error.value; if (error == null) { key = ""; onClose() } }, modifier = Modifier.fillMaxWidth()) { Text("保存语音连接") }
            }
        }
    }
}
