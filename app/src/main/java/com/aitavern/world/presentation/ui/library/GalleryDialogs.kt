package com.aitavern.world.presentation.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.*
import com.aitavern.world.presentation.viewmodel.GalleryViewModel
import com.aitavern.world.domain.engine.gallery.galleryMetadata
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Composable
internal fun GalleryChoice(label: String, selected: String, choices: List<Pair<String, String>>, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = choices.isNotEmpty()) {
            Text("$label · ${choices.firstOrNull { it.first == selected }?.second ?: "请选择"}")
        }
        DropdownMenu(open, { open = false }) {
            choices.forEach { (id, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { select(id); open = false }) }
        }
    }
}

@Composable
internal fun GalleryNameDialog(title: String, label: String, original: String, close: () -> Unit, save: (String) -> Unit) {
    var value by remember(original) { mutableStateOf(original) }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })
    }, confirmButton = { TextButton({ save(value.trim()) }, enabled = value.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}

@Composable
internal fun GalleryFolderDialog(parentId: String, world: String?, category: GalleryCategoryEntity?, model: GalleryViewModel, close: () -> Unit) {
    var title by remember(category?.id) { mutableStateOf(category?.name.orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(if (category == null) "新建子分类" else "管理子分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("名称") })
                if (category != null) Row {
                    TextButton({ model.run(close) { model.gallery.configureCategory(category, title, -1) } }, enabled = title.isNotBlank()) { Text("前移") }
                    TextButton({ model.run(close) { model.gallery.configureCategory(category, title, 1) } }, enabled = title.isNotBlank()) { Text("后移") }
                    TextButton({ confirm = true }) { Text("删除") }
                }
            }
        }, confirmButton = { TextButton({ model.run(close) {
            if (category == null) model.gallery.createCategory(parentId, title, world) else model.gallery.configureCategory(category, title)
        } }, enabled = title.isNotBlank()) { Text("保存") } }, dismissButton = { TextButton(close) { Text("取消") } })
    if (confirm && category != null) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("删除子分类？") },
        text = { Text("图片和下级文件夹会移到上一级。") },
        confirmButton = { TextButton({ model.run(close) { model.gallery.deleteCategory(category) } }) { Text("删除子分类") } },
        dismissButton = { TextButton({ confirm = false }) { Text("保留") } })
}

@Composable
internal fun GalleryTagManager(tags: List<GalleryTagEntity>, model: GalleryViewModel, close: () -> Unit) {
    var editing by remember { mutableStateOf<GalleryTagEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<GalleryTagEntity?>(null) }
    AlertDialog(onDismissRequest = close, title = { Text("图库触发提示词") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (editing == null) "新提示词" else "修改提示词") })
            TextButton({ model.run({ editing = null; name = "" }) { model.gallery.saveTag(editing?.id, name) } }, enabled = name.isNotBlank()) {
                Text(if (editing == null) "新增提示词" else "保存提示词")
            }
            for (tag in tags) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tag.name, Modifier.weight(1f))
                TextButton({ editing = tag; name = tag.name }) { Text("改名") }
                TextButton({ deleting = tag }) { Text("删除") }
            }
        }
    }, confirmButton = { TextButton(close) { Text("完成") } })
    deleting?.let { tag -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除提示词「${tag.name}」？") },
        text = { Text("所有关联图片都会移除这个提示词。") },
        confirmButton = { TextButton({ model.run({ deleting = null }) { model.gallery.deleteTag(tag.id) } }) { Text("删除提示词") } },
        dismissButton = { TextButton({ deleting = null }) { Text("保留") } }) }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun GalleryEditor(image: GalleryImageEntity, categories: List<GalleryCategoryEntity>, tags: List<GalleryTagEntity>,
    tagIds: Set<String>, scope: String?, contextTarget: GalleryTarget?, contextId: String?, model: GalleryViewModel,
    canAssignWorld: Boolean = false, onPreview: () -> Unit, onClose: () -> Unit) {
    val allBindings by model.bindings.collectAsState()
    var title by remember(image.id) { mutableStateOf(image.title) }
    var category by remember(image.id) { mutableStateOf(image.categoryId) }
    var common by remember(image.id) { mutableStateOf(image.isCommonFallback) }
    var shared by remember(image.id) { mutableStateOf(image.isInPublicPool) }
    var assignedWorld by remember(image.id) { mutableStateOf("") }
    var collectible by remember(image.id) { mutableStateOf(image.isCollectible) }
    var selected by remember(image.id) { mutableStateOf(tagIds) }
    var editBinding by remember(image.id) { mutableStateOf<GalleryBindingEntity?>(null) }
    var openBinding by remember(image.id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text("图片详情") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryInlineArt(image, model.gallery.storage)
            TextButton(onPreview) { Text("全屏预览") }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("标题") }, singleLine = true)
            GalleryChoice("分类", category, categoryChoices(categories)) { category = it }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (shared) "移出公共池" else "加入公共池", Modifier.weight(1f))
                Switch(shared, { shared = it }, Modifier.semantics { contentDescription = "加入公共池" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(common, { common = it }); Text("用作插图兜底") }
            if (canAssignWorld && image.sourceType != GallerySource.BUILTIN_ASSET.name) {
                val worlds by model.worlds.collectAsState()
                GalleryChoice("归入世界", assignedWorld, listOf("" to "保留未归属") + worlds.map { it.id to it.name }) { assignedWorld = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(collectible, { collectible = it }); Text("计入剧情图鉴") }
            Text("触发提示词", style = MaterialTheme.typography.titleSmall)
            Text("填写画面里的动作、人物或气氛，方便 AI 找到这张图。", style = MaterialTheme.typography.bodySmall)
            if (tags.isEmpty()) Text("在图库的「管理触发提示词」里添加后即可选用。", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { tag ->
                FilterChip(tag.id in selected, { selected = toggle(selected, tag.id) }, label = { Text(tag.name) })
            } }
            Text("关联与触发", style = MaterialTheme.typography.titleSmall)
            allBindings.filter { it.imageId == image.id }.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(GalleryTarget.entries.firstOrNull { it.name == row.targetType }?.label ?: row.targetType, Modifier.weight(1f))
                    TextButton({ editBinding = row; openBinding = true }) { Text("编辑") }
                    TextButton({ model.run { model.gallery.deleteBinding(row.id) } }) { Text("移除") }
                }
            }
            TextButton({ editBinding = null; openBinding = true }) { Text(if (contextTarget != null) "关联当前${contextTarget.label}" else "新增绑定") }
        }
    }, confirmButton = { TextButton({ model.run(onClose) {
        model.gallery.saveImage(image.copy(title = title, categoryId = category, isCommonFallback = common, isCollectible = collectible,
            isInPublicPool = shared), selected, assignedWorld.takeIf(String::isNotBlank))
    } }, enabled = title.isNotBlank()) { Text("保存") } }, dismissButton = { TextButton(onClose) { Text("关闭") } })
    if (openBinding) GalleryBindingEditor(image.copy(categoryId = category), editBinding, scope ?: image.worldId, contextTarget, contextId, model) { openBinding = false }
}

@Composable
internal fun GalleryBindingEditor(image: GalleryImageEntity, old: GalleryBindingEntity?, world: String?,
    contextTarget: GalleryTarget?, contextId: String?, model: GalleryViewModel, close: () -> Unit) {
    var kind by remember { mutableStateOf(old?.targetType?.let { key -> GalleryTarget.entries.firstOrNull { it.name == key } }
        ?: contextTarget ?: GalleryTarget.WORLD) }
    var target by remember { mutableStateOf(old?.targetId ?: contextId ?: world.takeIf { kind == GalleryTarget.WORLD }) }
    val categories by model.categories.collectAsState()
    val path = categories.associateBy { it.id }.galleryPath(image.categoryId)
    var alias by remember { mutableStateOf(galleryWords(old?.triggerKeywords).joinToString("，")) }
    var actions by remember { mutableStateOf(galleryWords(old?.actionKeywords).joinToString("，")) }
    var prefilled by remember { mutableStateOf(old != null) }
    val people by produceState<List<String>?>(null, world) {
        value = if (world == null) model.targets(null, GalleryTarget.CHARACTER).map { it.second }
            else (model.targets(world, GalleryTarget.CHARACTER) + model.targets(world, GalleryTarget.NPC)).map { it.second }
    }
    LaunchedEffect(path, people) {
        val names = people
        if (path.isNotEmpty() && !prefilled && names != null) {
            val defaults = galleryMetadata(path, names)
            if (alias.isBlank()) alias = defaults.subject.orEmpty()
            if (actions.isBlank()) actions = defaults.actions.joinToString("，")
            prefilled = true
        }
    }
    var emotions by remember { mutableStateOf(galleryWords(old?.emotionKeywords).joinToString("，")) }
    var variant by remember { mutableStateOf(old?.variantKey.orEmpty()) }
    var priority by remember { mutableStateOf((old?.priority ?: 1).toString()) }
    var default by remember { mutableStateOf(old?.isDefault ?: true) }
    val options by produceState(emptyList<Pair<String, String>>(), world, kind) {
        value = runCatching { model.targets(world, kind) }.getOrDefault(emptyList())
    }
    AlertDialog(onDismissRequest = close, title = { Text("绑定图片") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryChoice("用途", kind.name, GalleryTarget.entries.map { it.name to it.label }) { next ->
                kind = GalleryTarget.valueOf(next); target = null
            }
            if (kind !in listOf(GalleryTarget.COMMON_ACTION, GalleryTarget.COMMON_EMOTION)) {
                val chosen = options.find { it.first == target }
                val contextOption = if (target != null && chosen == null) listOf(requireNotNull(target) to "当前绑定目标") else emptyList()
                GalleryChoice("对象", target.orEmpty(), listOf("" to "仅按触发词") + contextOption + options) { target = it.ifBlank { null } }
            }
            OutlinedTextField(alias, { alias = it }, Modifier.fillMaxWidth(), label = { Text("触发词，用逗号分开") })
            OutlinedTextField(actions, { actions = it }, Modifier.fillMaxWidth(), label = { Text("动作词") })
            OutlinedTextField(emotions, { emotions = it }, Modifier.fillMaxWidth(), label = { Text("情绪词") })
            GalleryChoice("差分", variant, listOf("" to "通用", "night" to "夜晚", "rain" to "下雨", "snow" to "下雪",
                "morning" to "清晨")) { variant = it }
            OutlinedTextField(priority, { priority = it.filter(Char::isDigit).take(3) }, label = { Text("优先权重（1 到 100）") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(default, { default = it }); Text("设为默认图") }
        }
    }, confirmButton = { TextButton({
        val row = GalleryBindingEntity(old?.id ?: UUID.randomUUID().toString(), image.id, kind.name, target,
            variant.ifBlank { null }, toWords(alias), toWords(actions), toWords(emotions), priority.toIntOrNull() ?: 1, default)
        model.run(close) { model.gallery.saveBinding(row) }
    }, enabled = target != null || alias.isNotBlank() || actions.isNotBlank() || emotions.isNotBlank() || image.isCommonFallback) { Text("保存绑定") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun GalleryBatchDialog(action: String, ids: Set<String>, categories: List<GalleryCategoryEntity>, tags: List<GalleryTagEntity>,
    model: GalleryViewModel, onClose: () -> Unit, onSaved: () -> Unit) {
    var category by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    AlertDialog(onDismissRequest = onClose, title = { Text("$action · ${ids.size} 张") }, text = {
        when (action) {
            "移动分类" -> GalleryChoice("移到", category, categoryChoices(categories)) { category = it }
            "添加触发提示词" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag -> FilterChip(tag.id in selected, { selected = toggle(selected, tag.id) }, label = { Text(tag.name) }) }
            }
            "删除" -> Text("内置图仍会保留。有历史配图或图鉴记录的图片会归档，其他选中图片会删除。")
            else -> Text("对选中的图片应用这个设置。")
        }
    }, confirmButton = { TextButton({ model.run(onSaved) {
        when (action) {
            "移动分类" -> model.gallery.batchUpdate(ids, category = category)
            "添加触发提示词" -> model.gallery.batchUpdate(ids, tags = selected)
            "设为兜底" -> model.gallery.batchUpdate(ids, common = true)
            "移除兜底" -> model.gallery.batchUpdate(ids, common = false)
            "删除" -> model.gallery.removeImages(ids)
        }
    } }, enabled = action != "移动分类" || category.isNotBlank()) { Text("确定") } }, dismissButton = { TextButton(onClose) { Text("取消") } })
}

internal fun categoryChoices(categories: List<GalleryCategoryEntity>, commonPoolLabel: String? = null): List<Pair<String, String>> {
    val byId = categories.associateBy { it.id }
    return categories.map { row ->
        row.id to byId.galleryPath(row.id).joinToString(" › ") {
            if (it.id == GalleryAssetType.COMMON_POOL.name && commonPoolLabel != null) commonPoolLabel else it.name
        }
    }
}
internal fun galleryWords(raw: String?) = runCatching { Json.decodeFromString<List<String>>(raw.orEmpty()) }.getOrDefault(emptyList())
private fun toWords(value: String) = Json.encodeToString(value.split(',', '，', '、', '\n').map(String::trim)
    .filter(String::isNotBlank).distinct().take(30))
