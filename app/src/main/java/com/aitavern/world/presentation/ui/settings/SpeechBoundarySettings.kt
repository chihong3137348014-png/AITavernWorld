package com.aitavern.world.presentation.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.domain.model.SpeechBoundary
import com.aitavern.world.presentation.viewmodel.DialogueSpeechViewModel

@Composable
internal fun SpeechBoundarySettings(vm: DialogueSpeechViewModel, onClose: () -> Unit) {
    var rules by remember { mutableStateOf(vm.boundaries.value) }
    var start by remember { mutableStateOf("") }
    var end by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("对白标记设置", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text("返回") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("勾选要朗读的包裹形式。例如：云墨说【你好】，勾选【 → 】后只读“你好”。设置对所有世界生效。")
                    rules.forEachIndexed { index, rule ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(rule.enabled, { checked -> rules = rules.mapIndexed { i, r -> if (i == index) r.copy(enabled = checked) else r } }, modifier = Modifier.semantics { contentDescription = "朗读标记：${rule.start} → ${rule.end}" })
                            Text("${rule.start} → ${rule.end}", Modifier.weight(1f))
                            TextButton(onClick = { rules = rules.filterIndexed { i, _ -> i != index } }, enabled = rules.size > 1) { Text("删除") }
                        }
                    }
                    OutlinedTextField(start, { start = it }, label = { Text("开始标记") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(end, { end = it }, label = { Text("结束标记") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = {
                        val next = rules + SpeechBoundary(start, end)
                        try { com.aitavern.world.domain.model.SpeechBoundaries.validate(next); rules = next; start = ""; end = ""; error = null }
                        catch (e: Exception) { error = e.message }
                    }, enabled = rules.size < 12) { Text("添加标记") }
                    Text("最多 12 对，每个标记最多 16 个字符；按原文匹配。取消全部勾选后不识别对白。人物姓名仍需明确。", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = { vm.saveBoundaries(rules); error = vm.error.value; if (error == null) onClose() }, modifier = Modifier.fillMaxWidth()) { Text("保存对白标记") }
            }
        }
    }
}
