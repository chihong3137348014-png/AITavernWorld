package com.aitavern.world.presentation.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.*
import com.aitavern.world.presentation.viewmodel.GalleryViewModel
import java.util.UUID

@Composable
internal fun GalleryChoice(label: String, selected: String, choices: List<Pair<String, String>>, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = choices.isNotEmpty()) {
            Text("$label · ${choices.firstOrNull { it.first == selected }?.second ?: "请选择"}",
                maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    }, confirmButton = { TextButton({ save(value.trim()) }, enabled = value.isNotBlank()) { Text("确认") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}

@Composable
internal fun GalleryFolderDialog(parentId: String, world: String?, category: GalleryCategoryEntity?, model: GalleryViewModel,
    publicPool: Boolean, close: () -> Unit) {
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
            if (category == null) model.gallery.createCategory(parentId, title, world, publicPool)
            else model.gallery.configureCategory(category, title)
        } }, enabled = title.isNotBlank()) { Text("保存") } }, dismissButton = { TextButton(close) { Text("取消") } })
    if (confirm && category != null) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("删除子分类？") },
        text = { Text("图片会保留在其他子分类中。没有其他子分类的图片会留在一级分类，下级文件夹会移到上一级。") },
        confirmButton = { TextButton({ model.run(close) { model.gallery.deleteCategory(category) } }) { Text("删除子分类") } },
        dismissButton = { TextButton({ confirm = false }) { Text("保留") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GallerySubcategories(
    categories: List<GalleryCategoryEntity>, root: String, selected: Set<String>, onSelected: (Set<String>) -> Unit,
    model: GalleryViewModel, world: String?, publicPool: Boolean, parent: String = root,
) {
    var create by remember { mutableStateOf(false) }
    val choices = categoryChoices(categories, subcategoriesOnly = true, root = root)
    Text("子分类", style = MaterialTheme.typography.titleSmall)
    if (selected.isEmpty()) Text("未选择子分类，图片保留在一级分类。", style = MaterialTheme.typography.bodySmall)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(choices, key = { it.first }) { (id, name) ->
            FilterChip(id in selected, { onSelected(toggle(selected, id)) },
                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.widthIn(max = 240.dp).heightIn(min = 44.dp))
        }
        if (root.isNotBlank()) item {
            SuggestionChip({ create = true }, { Text("+ 新建子分类") }, modifier = Modifier.heightIn(min = 44.dp))
        }
    }
    if (create) GalleryNameDialog("新建子分类", "名称", "", { create = false }) { name ->
        model.run(onSuccess = { create = false }) {
            val row = model.gallery.createCategory(parent, name, world, publicPool)
            onSelected(selected + row.id)
        }
    }
}

@Composable
internal fun GalleryEditor(
    image: GalleryImageEntity, categories: List<GalleryCategoryEntity>, categoryIds: Set<String>,
    contextTarget: GalleryTarget?, contextId: String?, model: GalleryViewModel,
    canAssignWorld: Boolean = false, onDelete: (GalleryImageEntity) -> Unit,
    onPreview: () -> Unit, onClose: () -> Unit,
) {
    val allBindings by model.bindings.collectAsState()
    var title by remember(image.id) { mutableStateOf(image.title) }
    var root by remember(image.id) { mutableStateOf(image.categoryId) }
    var common by remember(image.id) { mutableStateOf(image.isCommonFallback) }
    var shared by remember(image.id) { mutableStateOf(image.isInPublicPool) }
    var assignedWorld by remember(image.id) { mutableStateOf("") }
    var collectible by remember(image.id) { mutableStateOf(image.isCollectible) }
    var selected by remember(image.id) { mutableStateOf(categoryIds) }
    val builtIn = image.sourceType == GallerySource.BUILTIN_ASSET.name
    val existingBindings = allBindings.filter { it.imageId == image.id }
    val contextualBinding = existingBindings.any { it.targetType == contextTarget?.name && it.targetId == contextId }
    AlertDialog(onDismissRequest = onClose, title = { Text("图片详情") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryInlineArt(image, model.gallery.storage)
            TextButton(onPreview) { Text("全屏预览") }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("标题") }, singleLine = true)
            GalleryChoice("一级分类", root, galleryRoots(categories, root)) { root = it; selected = emptySet() }
            GallerySubcategories(categories, root, selected, { selected = it }, model, image.worldId, image.worldId == null)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("加入公共池", Modifier.weight(1f))
                Switch(shared, { shared = it }, Modifier.semantics { contentDescription = "加入公共池" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(common, { common = it }); Text("用作插图兜底") }
            if (canAssignWorld && !builtIn) {
                val worlds by model.worlds.collectAsState()
                GalleryChoice("归入世界", assignedWorld, listOf("" to "保留未归属") + worlds.map { it.id to it.name }) { assignedWorld = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(collectible, { collectible = it }); Text("计入剧情图鉴") }
            if (existingBindings.isNotEmpty()) Text("已关联", style = MaterialTheme.typography.titleSmall)
            existingBindings.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(GalleryTarget.entries.firstOrNull { it.name == row.targetType }?.label ?: row.targetType, Modifier.weight(1f))
                    TextButton({ model.run { model.gallery.deleteBinding(row.id) } }) { Text("解除关联") }
                }
            }
            if (contextTarget != null && contextId != null && !contextualBinding) {
                TextButton({
                    model.run {
                        if (contextTarget == GalleryTarget.CHARACTER) {
                            model.gallery.bindCharacter(contextId, setOf(image.id), emptySet())
                        } else {
                            model.gallery.saveBinding(GalleryBindingEntity(UUID.randomUUID().toString(), image.id,
                                contextTarget.name, contextId, null, "[]", "[]", "[]", 1, true))
                        }
                    }
                }) { Text("关联当前${contextTarget.label}") }
            }
            if (builtIn) Text("内置素材", style = MaterialTheme.typography.bodySmall)
            else TextButton({ onDelete(image) }) { Text("删除图片", color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ model.run(onClose) {
        model.gallery.saveImage(image.copy(title = title, categoryId = root, isCommonFallback = common,
            isCollectible = collectible, isInPublicPool = shared), selected, assignedWorld.takeIf(String::isNotBlank))
    } }, enabled = title.isNotBlank()) { Text("保存") } }, dismissButton = { TextButton(onClose) { Text("关闭") } })
}

internal enum class GalleryBatchAction(val label: String) {
    CATEGORIES("修改子分类"), SHARE("加入公共池"), UNSHARE("移出公共池"), DELETE("删除图片"),
}

@Composable
internal fun GalleryTargetPicker(image: GalleryImageEntity, world: String?, initial: GalleryTarget,
    initialId: String?, model: GalleryViewModel, onClose: () -> Unit) {
    val kinds = listOf(GalleryTarget.CHARACTER, GalleryTarget.NPC, GalleryTarget.LOCATION)
    var kind by remember { mutableStateOf(initial) }
    var target by remember { mutableStateOf(initialId.orEmpty()) }
    val options by produceState(emptyList<Pair<String, String>>(), world, kind) {
        value = model.targets(world, kind).distinctBy { it.first }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("设为默认图") }, text = {
        Column {
            GalleryChoice("用途", kind.name, kinds.map { it.name to it.label }) { name ->
                kind = GalleryTarget.valueOf(name)
                target = ""
            }
            GalleryChoice("对象", target, options) { target = it }
            if (options.isEmpty()) Text("当前没有可以关联的${kind.label}。", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({ model.run(onClose) {
        model.gallery.saveBinding(GalleryBindingEntity(UUID.randomUUID().toString(), image.id,
            kind.name, target, null, "[]", "[]", "[]", 1, true))
    } }, enabled = options.any { it.first == target }) { Text("确认") } },
        dismissButton = { TextButton(onClose) { Text("取消") } })
}

@Composable
internal fun GalleryBatchDialog(
    action: GalleryBatchAction, images: List<GalleryImageEntity>, categories: List<GalleryCategoryEntity>,
    model: GalleryViewModel, onClose: () -> Unit, onSaved: () -> Unit,
) {
    val sharedWorld = images.map { it.worldId }.distinct().singleOrNull()
    var root by remember { mutableStateOf(images.map { it.categoryId }.distinct().singleOrNull().orEmpty()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val available = categories.filter { it.worldId == null || it.worldId == sharedWorld }
    val mutableImages = images.filterNot { it.sourceType == GallerySource.BUILTIN_ASSET.name }
    val ids = (if (action == GalleryBatchAction.DELETE) mutableImages else images).map { it.id }.toSet()
    AlertDialog(onDismissRequest = onClose, title = { Text("${action.label} · ${ids.size} 张") }, text = {
        when (action) {
            GalleryBatchAction.CATEGORIES -> Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("将所选图片的子分类替换为下面勾选的分类。")
                GalleryChoice("一级分类", root, galleryRoots(available, root)) { root = it; selected = emptySet() }
                if (root.isNotBlank()) GallerySubcategories(available, root, selected, { selected = it },
                    model, sharedWorld, sharedWorld == null)
            }
            GalleryBatchAction.DELETE -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("删除${if (ids.size == 1) "「${mutableImages.single().title}」" else "这 ${ids.size} 张图片"}后，旧聊天中的对应配图、图鉴记录和人物图库关联也会移除。")
                if (images.size != ids.size) Text("已跳过 ${images.size - ids.size} 张内置素材。")
            }
            GalleryBatchAction.SHARE -> Text("将选中的图片加入公共池，各世界可使用。")
            GalleryBatchAction.UNSHARE -> Text("将选中的图片移出公共池，原归属世界可继续使用。")
        }
    }, confirmButton = { TextButton({ model.run(onSaved) {
        when (action) {
            GalleryBatchAction.CATEGORIES -> model.gallery.batchUpdate(ids, category = root, categoryIds = selected)
            GalleryBatchAction.DELETE -> {
                model.gallery.removeImages(ids)
                model.status.value = "已删除 ${ids.size} 张图片"
            }
            GalleryBatchAction.SHARE -> model.gallery.batchUpdate(ids, publicPool = true)
            GalleryBatchAction.UNSHARE -> model.gallery.batchUpdate(ids, publicPool = false)
        }
    } }, enabled = ids.isNotEmpty() && (action != GalleryBatchAction.CATEGORIES || root.isNotBlank())) {
        Text(if (action == GalleryBatchAction.DELETE) "确认删除" else "确定",
            color = if (action == GalleryBatchAction.DELETE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    } }, dismissButton = { TextButton(onClose) { Text("取消") } })
}

internal fun galleryRoots(categories: List<GalleryCategoryEntity>, current: String = "") =
    categoryChoices(categories.filter { it.parentId == null &&
        (it.id in listOf("BACKGROUND", "CHARACTER", "CG") || it.id == current) })

internal fun categoryChoices(
    categories: List<GalleryCategoryEntity>, subcategoriesOnly: Boolean = false, root: String? = null,
): List<Pair<String, String>> {
    val byId = categories.associateBy { it.id }
    return categories.mapNotNull { row ->
        val path = byId.galleryPath(row.id)
        if (subcategoriesOnly && row.parentId == null || root != null && path.firstOrNull()?.id != root) return@mapNotNull null
        row.id to path.drop(if (root == null) 0 else 1).joinToString(" › ") {
            GalleryAssetType.entries.firstOrNull { type -> type.name == it.id }?.libraryLabel ?: it.name
        }
    }
}
