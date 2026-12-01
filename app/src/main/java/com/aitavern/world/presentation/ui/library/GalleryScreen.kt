package com.aitavern.world.presentation.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.*
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.ShelfSearch
import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.viewmodel.GalleryViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(collectibles: Boolean = false, world: String? = null, embedded: Boolean = false,
    target: GalleryTarget? = null, targetId: String? = null, onBack: () -> Unit = {},
    publicPool: Boolean = false, model: GalleryViewModel = hiltViewModel()) {
    val images by model.images.collectAsState()
    val categories by model.categories.collectAsState()
    val tags by model.tags.collectAsState()
    val imageTags by model.imageTags.collectAsState()
    val unlocks by model.unlocks.collectAsState()
    val bindings by model.bindings.collectAsState()
    val canImport = !collectibles
    val canOrganize = !collectibles && !publicPool
    val worldLibrary = embedded && world != null
    val busy by model.busy.collectAsState()
    val status by model.status.collectAsState()
    var type by rememberSaveable { mutableStateOf<GalleryAssetType?>(null) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var selectedImage by rememberSaveable { mutableStateOf<String?>(null) }
    var previewImage by rememberSaveable { mutableStateOf<String?>(null) }
    var importMenu by rememberSaveable { mutableStateOf(false) }
    var importCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var showUrl by remember { mutableStateOf(false) }
    var showFolder by remember { mutableStateOf(false) }
    var editFolder by remember { mutableStateOf<GalleryCategoryEntity?>(null) }
    var showTags by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(status) { status?.let { snackbar.showSnackbar(it); model.status.value = null } }
    val byCategory = categories.associateBy { it.id }
    val rootFolder = if (publicPool) GalleryAssetType.COMMON_POOL.name else type?.name
    val destination = folder ?: rootFolder ?: when (target) {
        GalleryTarget.CHARACTER, GalleryTarget.NPC -> GalleryAssetType.CHARACTER.name
        GalleryTarget.LOCATION, GalleryTarget.WORLD -> GalleryAssetType.BACKGROUND.name
        else -> GalleryAssetType.CG.name
    }
    val pickedCategory = importCategory ?: destination

    fun showImportDialog() {
        importCategory = null
        importMenu = true
    }

    fun showImportedImages(categoryId: String) {
        if (categoryId != destination || publicPool) query = ""
        val category = byCategory[categoryId] ?: return
        if (!publicPool) type = GalleryAssetType.entries.firstOrNull { it.name == category.assetType }
        folder = category.id.takeIf { category.parentId != null }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { values ->
        if (values.isNotEmpty()) {
            showImportedImages(pickedCategory)
            model.importUris(values, pickedCategory, world, publicPool)
        }
    }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { value ->
        value?.let {
            showImportedImages(pickedCategory)
            model.importFolder(it, pickedCategory, world, publicPool)
        }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { value ->
        value?.let {
            showImportedImages(pickedCategory)
            model.importZip(it, pickedCategory, world, publicPool)
        }
    }
    val tagIds = imageTags.groupBy { it.imageId }.mapValues { (_, values) -> values.map { it.tagId }.toSet() }
    val unlocked = unlocks.filter { it.worldId == world }.associateBy { it.imageId }
    val scoped = images.filter { image ->
        when {
            collectibles -> image.id in unlocked
            publicPool -> !image.archived && image.isInPublicPool
            worldLibrary -> !image.archived && image.worldId == world
            world != null -> image.availableIn(world)
            else -> !image.archived && (image.worldId == null || image.isInPublicPool)
        }
    }
    val usedCategories = scoped.flatMap { byCategory.galleryPath(it.categoryId) }.map { it.id }.toSet()
    val folders = categories.filter {
        if (publicPool) it.worldId == null && it.assetType == GalleryAssetType.COMMON_POOL.name
        else it.parentId == null || it.id in usedCategories || (canOrganize && it.worldId == world)
    }
    val importChoices = categoryChoices(
        folders.filter { it.worldId == null || it.worldId == world }
            .filter { publicPool || it.assetType != GalleryAssetType.COMMON_POOL.name },
        commonPoolLabel = "公共池",
    )
    val path = folder?.let(byCategory::galleryPath).orEmpty()
    val current = path.lastOrNull()
    LaunchedEffect(categories, folder) {
        if (categories.isNotEmpty() && folder != null && current == null) folder = null
    }
    BackHandler(enabled = current != null && current.parentId != null) {
        folder = current?.parentId?.takeUnless { it == rootFolder }
    }
    val tagNames = tags.associate { it.id to it.name }
    val bindingsByImage = bindings.groupBy { it.imageId }
    val visible = scoped.filter { image ->
        val imagePath = byCategory.galleryPath(image.categoryId)
        val terms = tagIds[image.id].orEmpty().mapNotNull(tagNames::get) + bindingsByImage[image.id].orEmpty().flatMap { binding ->
            galleryWords(binding.triggerKeywords) + galleryWords(binding.actionKeywords) + galleryWords(binding.emotionKeywords)
        }
        (type == null || byCategory[image.categoryId]?.assetType == type?.name) &&
            (folder == null || imagePath.any { it.id == folder }) &&
            (listOf(image.title) + imagePath.map { it.name } + terms).any { it.contains(query.trim(), true) }
    }.let { rows -> if (collectibles) rows.sortedByDescending { unlocked[it.id]?.unlockedAt } else rows }
    Scaffold(topBar = {
        if (!embedded) SubpageToolbar(title = { Text(if (collectibles) "剧情图鉴" else "关联图库素材") }, accent = TideAccent.BLUE,
            navigationIcon = { IconButton(onBack) { Icon(AppIcons.Back, "返回") } })
    }, snackbarHost = { SnackbarHost(snackbar) }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ShelfSearch(query, { query = it }, if (collectibles) "查找解锁记录" else "查找图片") }
                if (canImport) {
                    if (publicPool) {
                        FilledTonalButton(::showImportDialog, enabled = !busy) { Text("导入并加入公共池") }
                    } else {
                        IconButton(::showImportDialog, enabled = !busy) { Icon(Icons.Default.AddPhotoAlternate, "导入图片") }
                    }
                }
            }
            if (!publicPool) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(type == null, { type = null; folder = null; selection = emptySet() }, label = { Text("全部") }) }
                    items(GalleryAssetType.entries.filterNot { it == GalleryAssetType.COMMON_POOL }) { entry ->
                        FilterChip(type == entry, { type = entry; folder = null; selection = emptySet() }, label = { Text(entry.label) })
                    }
                }
            }
            val children = folders.filter { it.parentId == destination }
            if (rootFolder != null && (path.isNotEmpty() || children.isNotEmpty() || canImport)) {
                if (path.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val crumbs = path.filter { it.parentId != null }
                    item { TextButton({ folder = null }) { Text(if (publicPool) "公共池" else requireNotNull(type).label) } }
                    items(crumbs, key = { it.id }) { crumb ->
                        TextButton({ folder = crumb.id }) { Text("› ${crumb.name}") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(children, key = { it.id }) { category ->
                            SuggestionChip(onClick = { folder = category.id; selection = emptySet() },
                                label = { Text(category.name) }, icon = { Icon(Icons.Default.Folder, null, Modifier.size(18.dp)) })
                        }
                    }
                    if (canImport) {
                        if (current != null && !current.isBuiltIn && current.worldId == world)
                            IconButton({ editFolder = current; showFolder = true }) { Icon(Icons.Default.Edit, "管理子分类") }
                        IconButton({ editFolder = null; showFolder = true }) { Icon(Icons.Default.CreateNewFolder, "新建子分类") }
                    }
                }
            }
            if (canImport) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ showTags = true }) { Text("管理触发提示词") }
            }
            if (selection.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { TextButton({ selection = emptySet() }) { Text("取消选择 ${selection.size}") } }
                items(listOf("移动分类", "添加触发提示词", "设为兜底", "移除兜底", "删除")) { action ->
                    TextButton({ batch = action }, enabled = !busy) { Text(action) }
                }
            }
            if (visible.isEmpty()) Text(when {
                collectibles -> "还没有符合条件的解锁记录。"
                publicPool -> "没有符合条件的共享图片。可直接导入，也可在世界素材的图片详情中加入公共池。"
                else -> "没有符合条件的图片。"
            },
                Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(132.dp), Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalItemSpacing = 8.dp) {
                items(visible, key = { it.id }) { image ->
                    Surface(shape = MaterialTheme.shapes.medium, color = if (image.id in selection) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface, modifier = Modifier.clip(MaterialTheme.shapes.medium).combinedClickable(
                        onClick = {
                            if (collectibles) previewImage = image.id
                            else if (selection.isEmpty()) selectedImage = image.id else selection = toggle(selection, image.id)
                        }, onLongClick = if (!canOrganize) null else ({ selection = toggle(selection, image.id) }))) {
                        Column {
                            GalleryArt(image, model.gallery.storage,
                                Modifier.fillMaxWidth().aspectRatio(image.aspect.coerceIn(.6f, 1.8f)))
                            Text(image.title, Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    scoped.find { it.id == selectedImage }?.let { image ->
        GalleryEditor(image, categories.filter { it.worldId == null || it.worldId == image.worldId }, tags,
            tagIds[image.id].orEmpty(), image.worldId ?: world, target, targetId, model,
            canAssignWorld = !publicPool && image.worldId == null && !image.isInPublicPool,
            onPreview = { previewImage = image.id }, onClose = { selectedImage = null })
    }
    scoped.find { it.id == previewImage }?.let { GalleryPreview(it, model.gallery.storage) { previewImage = null } }
    if (importMenu) AlertDialog(
        onDismissRequest = { importMenu = false },
        title = { Text(if (publicPool) "导入并加入公共池" else "导入图片") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GalleryChoice("导入到", pickedCategory, importChoices) { importCategory = it }
                TextButton({ importMenu = false; picker.launch(arrayOf("image/*")) }) { Text("相册多选") }
                TextButton({ importMenu = false; tree.launch(null) }) { Text("导入文件夹") }
                TextButton({ importMenu = false; zip.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("导入 ZIP 图包") }
                TextButton({ importMenu = false; showUrl = true }) { Text("从图片地址导入") }
            }
        },
        confirmButton = { TextButton({ importMenu = false }) { Text("取消") } },
    )
    if (showUrl) GalleryNameDialog(if (publicPool) "导入并加入公共池" else "导入图片地址",
        "HTTPS 图片地址", "", { showUrl = false }) { url ->
        model.run(onSuccess = { showUrl = false; showImportedImages(pickedCategory) }) {
            model.gallery.importUrl(url, pickedCategory, world, publicPool)
            model.status.value = if (publicPool) "图片已加入公共池" else "图片已导入"
        }
    }
    if (showFolder && rootFolder != null) GalleryFolderDialog(destination, world, editFolder, model) { showFolder = false }
    if (showTags) GalleryTagManager(tags, model) { showTags = false }
    batch?.let { action -> GalleryBatchDialog(action, selection, folders, tags, model, onClose = { batch = null },
        onSaved = { selection = emptySet(); batch = null }) }
}

internal fun toggle(values: Set<String>, value: String): Set<String> = if (value in values) values - value else values + value
