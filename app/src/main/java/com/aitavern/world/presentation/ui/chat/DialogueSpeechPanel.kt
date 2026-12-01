package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.domain.model.*
import com.aitavern.world.presentation.viewmodel.DialogueSpeechViewModel

@Composable
internal fun DialogueSpeechPanel(world: String, branch: String, messageId: String, content: String,
    snapshot: StorySnapshot, settings: ReplyDisplaySettings,
    vm: DialogueSpeechViewModel = androidx.hilt.navigation.compose.hiltViewModel(), onClose: () -> Unit) {
    val people by vm.people.collectAsState()
    val lines by vm.lines.collectAsState()
    val status by vm.status.collectAsState()
    val running by vm.running.collectAsState()
    val error by vm.error.collectAsState()
    val ready by vm.ready.collectAsState()
    val boundaries by vm.boundaries.collectAsState()
    var showBoundaries by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(vm.configured()) }
    var showConnection by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SpeechPerson?>(null) }
    var voice by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf<Int?>(null) }
    var speakerName by remember { mutableStateOf("") }
    var speakerTraits by remember { mutableStateOf("") }
    LaunchedEffect(world, branch, messageId, content, settings, boundaries) { vm.prepare(world, branch, content, snapshot, settings) }
    DisposableEffect(vm) { onDispose { vm.close() } }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, vm) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.stop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.94f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row {
                    Text("人物对白朗读", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("先提取标记内的全部台词，再由副 AI 判断人物；不确定的台词请确认说话人。标记本身不朗读。")
                    Text("副 AI 判断会使用已有副 AI 连接并发送本幕正文；不会使用语音密钥。", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { showBoundaries = true }, enabled = !running) { Text("对白标记设置") }
                    Text(if (configured) "语音连接已配置 · ${vm.endpoint().removePrefix("https://").removeSuffix("/v1")}" else "请先到 设置 → 连接 → 语音连接 完成配置")
                    TextButton(onClick = { showConnection = true }, enabled = !running) { Text("语音连接设置") }
                    Text("点击朗读会把对白发送给所选语音节点；首次还会发送下方音色描述并生成参考声音。密钥加密保存在本机。", style = MaterialTheme.typography.bodySmall)
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                    if (!ready || running) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val speakingPeople = people.filter { p -> lines.any { it.personId == p.id } }
                    for (person in speakingPeople) {
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(person.name, style = MaterialTheme.typography.titleMedium)
                                Text(vm.description(person), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { editing = person; voice = vm.description(person) }, enabled = !running) { Text("调整专属音色") }
                            }
                        }
                    }
                    if (lines.any { it.personId.isBlank() }) TextButton(onClick = vm::retrySpeakers, enabled = ready && !running) { Text("重新判断说话人") }
                    lines.forEachIndexed { index, line ->
                        Text("${index + 1}. ${line.name}：“${line.text}”")
                        val suggestion = people.firstOrNull { it.id == line.suggestedPersonId }
                        if (line.personId.isBlank() && suggestion != null) TextButton(onClick = { vm.assign(index, suggestion.id) }, enabled = ready && !running) { Text("确认第 ${index + 1} 句由${suggestion.name}说") }
                        TextButton(onClick = { choosing = index; speakerName = ""; speakerTraits = "" }, enabled = ready && !running,
                            modifier = Modifier.semantics { contentDescription = "选择第${index + 1}句说话人" }) { Text(if (line.personId.isBlank()) "指定说话人" else "更换说话人") }
                    }
                }
                Text("首次设计声音，后续沿用参考音频；效果取决于节点的音色设计与克隆能力。", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = vm::play, enabled = ready && configured && lines.isNotEmpty() && lines.none { it.personId.isBlank() } && !running) { Text("朗读人物对白") }
                    OutlinedButton(onClick = vm::stop, enabled = running) { Text("停止") }
                }
            }
        }
    }
    if (showConnection) com.aitavern.world.presentation.ui.settings.SpeechConnectionSettings(vm) { showConnection = false; configured = vm.configured() }
    if (showBoundaries) com.aitavern.world.presentation.ui.settings.SpeechBoundarySettings(vm) { showBoundaries = false }
    choosing?.let { index -> AlertDialog(onDismissRequest = { choosing = null }, title = { Text("第 ${index + 1} 句由谁说？") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(lines.getOrNull(index)?.text.orEmpty())
            people.forEach { person -> TextButton(onClick = { vm.assign(index, person.id); choosing = null }) { Text("使用：${person.name}") } }
            Text("也可新增临时朗读人物，不会修改人物档案。")
            OutlinedTextField(speakerName, { speakerName = it }, label = { Text("临时人物姓名") }, singleLine = true)
            OutlinedTextField(speakerTraits, { speakerTraits = it }, label = { Text("声音或人物描述（可选）") })
        } }, confirmButton = { TextButton(onClick = { vm.addSpeaker(index, speakerName, speakerTraits); if (vm.error.value == null) choosing = null }, enabled = speakerName.isNotBlank() && speakerName.length <= 60 && speakerTraits.length <= 1200) { Text("新增并使用") } },
        dismissButton = { TextButton(onClick = { choosing = null }) { Text("取消") } }) }
    editing?.let { person -> AlertDialog(onDismissRequest = { editing = null }, title = { Text("${person.name}的专属音色") },
        text = { Column { Text("可写声音、语速、口音等。更改后会重新设计参考声音。"); OutlinedTextField(voice, { voice = it }, modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), label = { Text("音色描述") }) } },
        confirmButton = { TextButton(onClick = { vm.saveVoice(person, voice); if (vm.error.value == null) editing = null }, enabled = voice.isNotBlank() && voice.length <= 2200) { Text("保存音色") } },
        dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } }) }
}
