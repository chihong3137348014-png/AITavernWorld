package com.aitavern.world.presentation.ui.character

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.CardCoverEditor
import com.aitavern.world.presentation.ui.common.rememberCoverPicker
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.viewmodel.CharacterViewModel
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.domain.model.CharacterProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterDetailScreen(
    characterId: String,
    viewModel: CharacterViewModel,
    onNavigateBack: () -> Unit,
    onReadBook: (() -> Unit)? = null,
    onBindGallery: (() -> Unit)? = null,
) {
    var isEditing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var personality by remember { mutableStateOf("") }
    var scenario by remember { mutableStateOf("") }
    var firstMessage by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showRefine by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val refining by viewModel.refining.collectAsState()
    val deleting by viewModel.isLoading.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val editError by viewModel.editError.collectAsState()
    val savingCover by viewModel.savingCover.collectAsState()
    val coverFeedback by viewModel.coverFeedback.collectAsState()
    val chooseCover = rememberCoverPicker({ viewModel.setCover(characterId, it) }, { viewModel.coverFeedback.value = it })
    DisposableEffect(characterId) { onDispose { viewModel.cancelRefinement() } }

    val character by viewModel.currentCharacter.collectAsState()
    val bookPreview = remember(character) { character?.let { runCatching { STCharacterBookConverter.convert(it, "preview") } } }

    LaunchedEffect(characterId) {
        viewModel.loadCharacter(characterId)
    }

    LaunchedEffect(character?.id) {
        character?.let { c ->
            name = c.name
            description = CharacterProfile.plainDescription(c)
            profile = CharacterProfile.read(c)
            personality = c.personality
            scenario = c.scenario
            firstMessage = c.firstMessage
            systemPrompt = c.systemPrompt ?: ""
            tags = c.tags
        }
    }

    Scaffold(
        topBar = {
            SubpageToolbar(accent = TideAccent.LILAC,
                title = { Text(if (isEditing) "编辑角色名片" else name.ifBlank { "星梦角色卡" }, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, "返回")
                    }
                },
                actions = {
                    if (!isEditing && character != null && onBindGallery != null)
                        IconButton(onClick = onBindGallery) { Icon(Icons.Default.Image, "关联图库素材") }
                    TextButton(onClick = { showRefine = true; viewModel.editError.value = null }, enabled = character != null && !refining && !deleting) { Text("AI 修改") }
                    IconButton(onClick = {
                        if (isEditing) {
                            character?.let { c ->
                                viewModel.updateCharacter(
                                    CharacterProfile.apply(c.copy(
                                        name = name,
                                        description = description,
                                        personality = personality,
                                        scenario = scenario,
                                        firstMessage = firstMessage,
                                        systemPrompt = systemPrompt.ifBlank { null },
                                        tags = tags
                                    ), profile)
                                ) { isEditing = false }
                            }
                        }
                        if (!isEditing) isEditing = true
                    }, enabled = character != null && !refining && !deleting && !savingCover && (!isEditing || name.isNotBlank())) {
                        Icon(if (isEditing) Icons.Default.Check else Icons.Default.Edit, if (isEditing) "保存" else "编辑")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            character?.takeIf { it.id == characterId }?.let { row ->
                item {
                    CardCoverEditor(row.avatarPath, row.name, savingCover, coverFeedback, chooseCover,
                        { viewModel.setCover(characterId, null) }, editable = isEditing)
                }
            }
            if (refining) item { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("X 正在修改，原人物尚未改变。") }
            editError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (isEditing) item { Text("修改草稿 · 保存后生效", color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { character?.let { c ->
                    name = c.name; description = CharacterProfile.plainDescription(c); profile = CharacterProfile.read(c)
                    personality = c.personality; scenario = c.scenario; firstMessage = c.firstMessage; systemPrompt = c.systemPrompt.orEmpty(); tags = c.tags
                }; isEditing = false }) { Text("放弃本次修改") } }
            if (character != null && !isEditing) item {
                OutlinedButton(onClick = { confirmDelete = true }, enabled = !refining && !deleting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.DeleteOutline, null)
                    Spacer(Modifier.width(8.dp))
                    Text("删除人物")
                }
            }
            if (character?.sourceJson != null) item {
                DetailCard("酒馆资料保存", "原卡的作者备注、备用开场、未知字段和扩展配置已保留。加入世界后接入随卡世界书；未支持的条目规则会说明原因。正则、脚本及媒体资源暂未接入执行。")
            }
            item {
                if (isEditing) {
                    EditField("名称", name, { name = it })
                    EditField("标签（逗号分隔）", tags, { tags = it })
                    EditField("描述", description, { description = it }, large = true)
                    EditField("性格", personality, { personality = it }, large = true)
                    EditField("场景", scenario, { scenario = it }, large = true)
                    EditField("首条消息", firstMessage, { firstMessage = it }, large = true)
                    EditField("系统提示词", systemPrompt, { systemPrompt = it }, large = true)
                } else {
                    DetailCard("描述", description.ifBlank { "暂无" })
                    DetailCard("性格", personality.ifBlank { "暂无" })
                    DetailCard("场景", scenario.ifBlank { "暂无" })
                    DetailCard("首条消息", firstMessage.ifBlank { "暂无" })
                    if (systemPrompt.isNotBlank()) {
                        DetailCard("系统提示词", systemPrompt)
                    }
                }
            }
            items(CharacterProfile.labels(profile).entries.toList(), key = { "profile-${it.key}" }) { (key, label) ->
                if (isEditing) EditField(label, profile[key].orEmpty(), { profile = profile + (key to it) }, large = true)
                else if (!profile[key].isNullOrBlank()) DetailCard(label, profile[key].orEmpty())
            }
            if (character?.characterBook != null) {
                if (onReadBook != null) item { Button(onClick = onReadBook, modifier = Modifier.fillMaxWidth()) { Text("打开独立资料条目页面") } }
                item { Text("随卡世界书", style = MaterialTheme.typography.titleMedium) }
                bookPreview?.exceptionOrNull()?.let { failure -> item { DetailCard("设定读取失败", failure.message ?: "世界书格式错误") } }
                val entries = bookPreview?.getOrNull().orEmpty()
                if (entries.isEmpty() && bookPreview?.isSuccess == true) item { Text("这份世界书没有条目。") }
                if (onReadBook == null) items(entries, key = { it.id }) { entry ->
                    DetailCard(entry.name + if (entry.isEnabled) "" else "（原卡已停用）", entry.content.ifBlank { "内容为空" })
                } else item { Text("已保留 ${entries.size} 条资料，打开条目页面查看原文与规则。") }
                item { Text("这里展示原卡设定。加入世界后按关键词和规则扫描，可在世界的人物页单独停用。", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { if (!deleting) confirmDelete = false },
        title = { Text("删除「$name」？") },
        text = { Text("人物会从资料库及使用它的世界移除，世界、世界书和聊天记录会保留。") },
        confirmButton = {
            TextButton(enabled = !deleting, onClick = {
                confirmDelete = false
                viewModel.deleteCharacter(characterId, onNavigateBack)
            }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
    )
    if (showRefine) AlertDialog(onDismissRequest = { viewModel.cancelRefinement(); showRefine = false }, title = { Text("让 X 修改这个人物") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("说明要润色、补全或调整哪些部分。生成结果先作为草稿，不会立即覆盖人物。")
            OutlinedTextField(feedback, { feedback = it }, label = { Text("本次修改要求") }, minLines = 3, maxLines = 8, enabled = !refining)
            if (refining) LinearProgressIndicator(Modifier.fillMaxWidth())
            editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } }, confirmButton = { TextButton(onClick = {
            character?.let { c ->
                val base = CharacterProfile.apply(c.copy(name = name, description = description, personality = personality, scenario = scenario,
                    firstMessage = firstMessage, systemPrompt = systemPrompt.takeIf { it.isNotBlank() }, tags = tags), profile)
                viewModel.refineCharacter(base, feedback) { draft ->
                    name = draft.name; description = CharacterProfile.plainDescription(draft); profile = CharacterProfile.read(draft)
                    personality = draft.personality; scenario = draft.scenario; firstMessage = draft.firstMessage
                    systemPrompt = draft.systemPrompt.orEmpty(); isEditing = true; showRefine = false
                }
            }
        }, enabled = !refining && feedback.isNotBlank()) { Text("生成修改草稿") } },
        dismissButton = { TextButton(onClick = { viewModel.cancelRefinement(); showRefine = false }) { Text(if (refining) "停止并保留原稿" else "取消") } })
}

@Composable
private fun DetailCard(label: String, content: String) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(content, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun EditField(label: String, value: String, onChange: (String) -> Unit, large: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        minLines = if (large) 3 else 1,
        maxLines = if (large) 10 else 1
    )
}
