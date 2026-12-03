package com.aitavern.world.presentation.ui.character

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.rememberCoverPicker
import com.aitavern.world.presentation.ui.common.ShelfCover
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.viewmodel.CharacterViewModel
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.domain.model.CharacterProfile
import com.aitavern.world.presentation.ui.library.categoryChoices

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterDetailScreen(
    characterId: String,
    viewModel: CharacterViewModel,
    onNavigateBack: () -> Unit,
    onReadBook: (() -> Unit)? = null,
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
    val galleryBusy by viewModel.galleryBusy.collectAsState()
    val allImages by viewModel.gallery.images.collectAsState(initial = emptyList())
    val galleryCategories by viewModel.gallery.categories.collectAsState(initial = emptyList())
    val imageCategories by viewModel.gallery.imageCategories.collectAsState(initial = emptyList())
    val characterCategories by viewModel.gallery.characterCategories.collectAsState(initial = emptyList())
    val boundImages by remember(characterId) { viewModel.gallery.characterImages(characterId) }.collectAsState(initial = emptyList())
    val categoryNames = remember(galleryCategories) { galleryCategories.associate { it.id to it.name } }
    val categoryPaths = remember(galleryCategories) { categoryChoices(galleryCategories, subcategoriesOnly = true).toMap() }
    val memberships = remember(imageCategories, categoryNames) {
        imageCategories.groupBy { it.imageId }.mapValues { (_, rows) -> rows.mapNotNull { categoryNames[it.categoryId] } }
    }
    val boundCategories = characterCategories.filter { it.characterId == characterId }.mapNotNull { row ->
        categoryPaths[row.categoryId]?.let { row.categoryId to it }
    }
    var showCoverSources by remember { mutableStateOf(false) }
    var galleryPicker by remember { mutableStateOf<CharacterGalleryPickerMode?>(null) }
    var menu by remember { mutableStateOf(false) }
    var showCardNotes by remember { mutableStateOf(false) }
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
                    if (!isEditing && character?.id == characterId) Box {
                        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "更多人物操作") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("AI 修改") }, onClick = {
                                menu = false; showRefine = true; viewModel.editError.value = null
                            }, enabled = !refining && !deleting)
                            DropdownMenuItem(text = { Text("删除人物", color = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; confirmDelete = true },
                                enabled = !refining && !deleting && !galleryBusy && !savingCover)
                        }
                    }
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
                    CharacterHeader(row.name, row.avatarPath, CharacterProfile.plainDescription(row).lineSequence()
                        .firstOrNull { it.isNotBlank() }.orEmpty(), savingCover, coverFeedback,
                        onChoose = { viewModel.coverFeedback.value = null; showCoverSources = true },
                        onEdit = if (!isEditing) ({ isEditing = true }) else null)
                }
                if (!isEditing) item {
                    CharacterGallery(characterId, boundImages, memberships, boundCategories, viewModel) {
                        viewModel.galleryFeedback.value = null
                        galleryPicker = CharacterGalleryPickerMode.BIND
                    }
                }
            }
            if (refining) item { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("X 正在修改，原人物尚未改变。") }
            editError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (isEditing) item { Text("修改草稿 · 保存后生效", color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { character?.let { c ->
                    name = c.name; description = CharacterProfile.plainDescription(c); profile = CharacterProfile.read(c)
                    personality = c.personality; scenario = c.scenario; firstMessage = c.firstMessage; systemPrompt = c.systemPrompt.orEmpty(); tags = c.tags
                }; isEditing = false }) { Text("放弃本次修改") } }
            if (character?.id == characterId) item {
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
            if (character?.sourceJson != null && !isEditing) item {
                TextButton({ showCardNotes = !showCardNotes }) {
                    Text(if (showCardNotes) "收起酒馆资料说明" else "酒馆资料说明", style = MaterialTheme.typography.labelMedium)
                }
                if (showCardNotes) Text("原卡的作者备注、备用开场和扩展配置已保留。加入世界后会接入随卡世界书。正则、脚本及媒体资源的执行情况见导入时的兼容说明。",
                    Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showCoverSources) AlertDialog(onDismissRequest = { showCoverSources = false }, title = { Text("更换封面") },
        text = { Column {
            TextButton({ showCoverSources = false; chooseCover() }) { Text("从本地上传") }
            TextButton({ showCoverSources = false; galleryPicker = CharacterGalleryPickerMode.COVER }) { Text("从图库选择") }
            TextButton({ showCoverSources = false; galleryPicker = CharacterGalleryPickerMode.BOUND_COVER },
                enabled = boundImages.isNotEmpty()) { Text("从专属图库选择") }
            if (!character?.avatarPath.isNullOrBlank()) TextButton({
                showCoverSources = false; viewModel.setCover(characterId, null)
            }) { Text("移除封面") }
        } }, confirmButton = { TextButton({ showCoverSources = false }) { Text("关闭") } })
    galleryPicker?.let { mode ->
        val images = if (mode == CharacterGalleryPickerMode.BOUND_COVER) boundImages else allImages.filterNot { it.archived }
        CharacterGalleryPicker(mode, images, galleryCategories, memberships, viewModel,
            onBind = { chosenImages, chosenCategories ->
                viewModel.bindGallery(characterId, chosenImages, chosenCategories) { galleryPicker = null }
            }, onCover = { viewModel.setGalleryCover(characterId, it) { galleryPicker = null } },
            onClose = { galleryPicker = null })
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
private fun CharacterHeader(name: String, cover: String?, summary: String, busy: Boolean, feedback: String?,
    onChoose: () -> Unit, onEdit: (() -> Unit)?) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val frame = Modifier.width(80.dp).height(104.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = !busy, onClickLabel = "更换封面", onClick = onChoose)
                if (cover.isNullOrBlank()) Surface(frame, color = MaterialTheme.colorScheme.surface) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Person, "选择人物封面", Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                } else ShelfCover(cover, name, name.hashCode(), frame)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (summary.isNotBlank()) TierHighlightedText(summary, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onChoose, enabled = !busy, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text(if (cover.isNullOrBlank()) "选择封面" else "更换封面")
                    }
                }
                if (onEdit != null) IconButton(onEdit, enabled = !busy) { Icon(Icons.Default.Edit, "编辑人物资料") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun DetailCard(label: String, content: String) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            TierHighlightedText(content, style = MaterialTheme.typography.bodyMedium)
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
