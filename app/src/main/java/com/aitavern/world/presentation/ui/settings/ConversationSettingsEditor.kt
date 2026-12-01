package com.aitavern.world.presentation.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.ConversationSettings
import com.aitavern.world.domain.model.PromptRole

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ConversationSettingsEditor(settings: ConversationSettings, onSave: (ConversationSettings) -> Unit) {
    var userName by remember(settings) { mutableStateOf(settings.userName) }
    var persona by remember(settings) { mutableStateOf(settings.persona) }
    var overrideNote by remember(settings) { mutableStateOf(settings.authorsNote != null) }
    var note by remember(settings) { mutableStateOf(settings.authorsNote.orEmpty()) }
    var depth by remember(settings) { mutableStateOf(settings.noteDepth.toString()) }
    var role by remember(settings) { mutableStateOf(settings.noteRole) }
    var storyLength by remember(settings) { mutableStateOf(settings.storyTargetChars.toString()) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI 如何称呼你，以及你在故事里的身份。人设由预设中的“Persona Description”开关决定是否加入提示词。", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(userName, { userName = it }, label = { Text("你的名字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(persona, { persona = it }, label = { Text("你的人设") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(storyLength, { storyLength = it }, label = { Text("希望每次剧情约多少字（500–6000）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("这是叙事目标，实际长度受模型和预设回复额度影响。内置默认额度已提高；导入预设保留原额度，可在预设设置调整。", style = MaterialTheme.typography.bodySmall)
        HorizontalDividerCompat()
        Row { Text("单独设置作者注释", Modifier.weight(1f)); Switch(overrideNote, { overrideNote = it }) }
        Text(if (overrideNote) "注释帮助 AI 保持当前剧情方向。留空会清除预设注释，但世界书前后插入仍保留。"
            else "作者注释跟随当前预设。", style = MaterialTheme.typography.bodySmall)
        if (overrideNote) {
            OutlinedTextField(note, { note = it }, label = { Text("作者注释") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(depth, { depth = it }, label = { Text("距最新消息的深度（0 表示放在最后）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("注释消息身份", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(PromptRole.SYSTEM to "系统", PromptRole.USER to "用户", PromptRole.ASSISTANT to "角色").forEach { (value, label) ->
                    FilterChip(selected = role == value, onClick = { role = value }, label = { Text(label) })
                }
            }
        }
        Button(onClick = { onSave(ConversationSettings(userName.trim(), persona, if (overrideNote) note else null,
            if (overrideNote) depth.toInt() else settings.noteDepth, role, storyLength.toInt())) },
            enabled = userName.isNotBlank() && storyLength.toIntOrNull() in 500..6000 && (!overrideNote || depth.toIntOrNull() in 0..1000), modifier = Modifier.fillMaxWidth()) { Text("保存") }
    }
}

@Composable
private fun HorizontalDividerCompat() { Divider() }
