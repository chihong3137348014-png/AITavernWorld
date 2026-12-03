package com.aitavern.world.presentation.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
fun GalleryScreen(
    collectibles: Boolean = false, world: String? = null, embedded: Boolean = false,
    target: GalleryTarget? = null, targetId: String? = null, onBack: () -> Unit = {},
    publicPool: Boolean = false, model: GalleryViewModel = hiltViewModel(),
) {
    val images by model.images.collectAsState()
    val categories by model.categories.collectAsState()
    val memberships by model.imageCategories.collectAsState()
    val unlocks by model.unlocks.collectAsState()
    val canManage = !collectibles
    val worldLibrary = embedded && world != null
    val busy by model.busy.collectAsState()
    val status by model.status.collectAsState()
    var type by rememberSaveable { mutableStateOf<GalleryAssetType?>(null) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var managing by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var selectedImage by rememberSaveable { mutableStateOf<String?>(null) }
    var previewImage by rememberSaveable { mutableStateOf<String?>(null) }
    var quickMenu by remember { mutableStateOf<String?>(null) }
    var importMenu by rememberSaveable { mutableStateOf(false) }
    var importRoot by rememberSaveable { mutableStateOf("CG") }
    var importPath by rememberSaveable { mutableStateOf<String?>(null) }
    var importCategories by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var showUrl by rememberSaveable { mutableStateOf(false) }
    var showFolder by remember { mutableStateOf(false) }
    var editFolder by remember { mutableStateOf<GalleryCategoryEntity?>(null) }
    var batch by remember { mutableStateOf<GalleryBatchAction?>(null) }
    var deleteOne by remember { mutableStateOf<GalleryImageEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(status) { status?.let { snackbar.showSnackbar(it); model.status.value = null } }

    val byCategory = remember(categories) { categories.associateBy { it.id } }
    val categoryIds = remember(memberships) {
        memberships.groupBy { it.imageId }.mapValues { (_, values) -> values.map { it.categoryId }.toSet() }
    }
    val unlocked = remember(unlocks, world) { unlocks.filter { it.worldId == world }.associateBy { it.imageId } }
    val scoped = remember(images, collectibles, unlocked, publicPool, worldLibrary, world) {
        images.filter { image ->
            when {
                collectibles -> image.id in unlocked
                publicPool -> !image.archived && (image.isInPublicPool ||
                    image.worldId == null && image.sourceType != GallerySource.BUILTIN_ASSET.name)
                worldLibrary -> !image.archived && image.worldId == world
                world != null -> image.availableIn(world)
                else -> !image.archived
            }
        }
    }
    val paths = remember(scoped, categoryIds, byCategory) {
        scoped.associate { image ->
            val ids = categoryIds[image.id].orEmpty().ifEmpty { setOf(image.categoryId) }
            image.id to ids.map(byCategory::galleryPath)
        }
    }
    val usedCategories = remember(paths) { paths.values.flatten().flatten().map { it.id }.toSet() }
    val folders = categories.filter { it.parentId == null || it.id in usedCategories || (canManage && it.worldId == world) }
    val writableCategories = categories.filter { it.worldId == null || it.worldId == world }
    val rootFolder = type?.name
    val current = folder?.let(byCategory::get)
    val path = folder?.let(byCategory::galleryPath).orEmpty()
    val destination = folder ?: rootFolder
    fun pathNames(id: String) = byCategory.galleryPath(id).map { it.name.lowercase() }
    fun historical(image: GalleryImageEntity) = image.categoryId !in listOf("BACKGROUND", "CHARACTER", "CG") ||
        publicPool && !image.isInPublicPool

    fun showImport() {
        importRoot = when {
            rootFolder in listOf("BACKGROUND", "CHARACTER", "CG") -> requireNotNull(rootFolder)
            target in listOf(GalleryTarget.CHARACTER, GalleryTarget.NPC) -> "CHARACTER"
            target in listOf(GalleryTarget.LOCATION, GalleryTarget.WORLD) -> "BACKGROUND"
            else -> "CG"
        }
        importPath = folder?.takeIf {
            (publicPool || current?.worldId == null || current.worldId == world) &&
                byCategory.galleryPath(it).firstOrNull()?.id == importRoot
        }
        importCategories = arrayListOf<String>().apply { importPath?.let(::add) }
        importMenu = true
    }

    fun showImportedImages() {
        query = ""
        type = GalleryAssetType.valueOf(importRoot)
        folder = importPath?.takeIf { it in importCategories } ?: importCategories.singleOrNull()
    }

    fun importDestination() = importPath?.takeIf { it in importCategories } ?: importRoot
    fun explicitImportCategories() = importCategories.filter { byCategory[it]?.worldId.let { owner -> owner == null || owner == world } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { values ->
        if (values.isNotEmpty()) {
            showImportedImages()
            model.importUris(values, importDestination(), world, publicPool, explicitImportCategories())
        }
    }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            showImportedImages()
            model.importFolder(uri, importDestination(), world, publicPool, explicitImportCategories())
        }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            showImportedImages()
            model.importZip(uri, importDestination(), world, publicPool, explicitImportCategories())
        }
    }
    LaunchedEffect(categories, folder) {
        if (categories.isNotEmpty() && folder != null && current == null) folder = null
    }
    BackHandler(enabled = managing || rootFolder != null) {
        if (managing) managing = false
        else if (folder == null) type = null
        else folder = current?.parentId?.takeUnless { it == rootFolder }
        selection = emptySet()
    }
    val needle = query.trim()
    val currentNames = folder?.let(::pathNames).orEmpty()
    val visible = scoped.filter { image ->
        val imagePaths = paths[image.id].orEmpty()
        val inType = when (type) {
            GalleryAssetType.COMMON_POOL -> historical(image)
            null -> !publicPool || image.isInPublicPool
            else -> !historical(image) && image.categoryId == rootFolder
        }
        val inFolder = folder == null || imagePaths.any { route ->
            if (publicPool) route.take(currentNames.size).map { it.name.lowercase() } == currentNames
            else route.any { it.id == folder }
        }
        inType && inFolder && (image.title.contains(needle, true) ||
            imagePaths.any { route -> route.any { it.name.contains(needle, true) } })
    }.let { rows -> if (collectibles) rows.sortedByDescending { unlocked[it.id]?.unlockedAt } else rows }
    val chosen = scoped.filter { it.id in selection }
    Scaffold(topBar = {
        if (!embedded) SubpageToolbar(title = { Text(if (collectibles) "剧情图鉴" else "关联图库素材") }, accent = TideAccent.BLUE,
            navigationIcon = { IconButton(onBack) { Icon(AppIcons.Back, "返回") } })
    }, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (managing && chosen.isNotEmpty()) Surface(tonalElevation = 3.dp) {
            LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                item { Text("已选 ${chosen.size} 张", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium) }
                items(GalleryBatchAction.entries.filter { it != if (publicPool) GalleryBatchAction.SHARE else GalleryBatchAction.UNSHARE }) { action ->
                    TextButton({ batch = action }, enabled = !busy && (action != GalleryBatchAction.DELETE ||
                        chosen.any { it.sourceType != GallerySource.BUILTIN_ASSET.name })) {
                        Text(if (action == GalleryBatchAction.DELETE) "删除" else action.label,
                            color = if (action == GalleryBatchAction.DELETE && !busy) MaterialTheme.colorScheme.error else LocalContentColor.current)
                    }
                }
            }
        }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    ShelfSearch(query, { query = it }, if (collectibles) "查找解锁记录" else "查找图片")
                }
                if (canManage) {
                    IconButton(::showImport, enabled = !busy) { Icon(Icons.Default.AddPhotoAlternate, "导入图片") }
                    IconToggleButton(managing, { managing = it; selection = emptySet() }, enabled = !busy) {
                        Icon(if (managing) Icons.Default.Close else Icons.Default.Checklist,
                            if (managing) "退出多选" else "多选图片")
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(GalleryAssetType.entries.filter { it != GalleryAssetType.COMMON_POOL || scoped.any(::historical) }) { entry ->
                    FilterChip(type == entry, {
                        type = entry.takeUnless { it == type && folder == null }
                        folder = null
                        selection = emptySet()
                    }, label = { Text(entry.libraryLabel, maxLines = 1) }, modifier = Modifier.heightIn(min = 44.dp))
                }
            }
            if (destination != null) {
                val children = if (publicPool) folders.filter {
                    it.parentId != null && pathNames(it.parentId) == pathNames(destination)
                }.groupBy { it.name.lowercase() }.values.map { sameName ->
                    sameName.firstOrNull { it.worldId == null } ?: sameName.first()
                } else folders.filter { it.parentId == destination }
                if (path.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    item { TextButton({ folder = null; selection = emptySet() }) { Text(requireNotNull(type).libraryLabel) } }
                    items(path.filter { it.parentId != null }, key = { it.id }) { crumb ->
                        TextButton({ folder = crumb.id; selection = emptySet() }) {
                            Text("› ${crumb.name}", Modifier.widthIn(max = 160.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                val writableFolder = current == null || current.worldId == world
                if (children.isNotEmpty() || canManage && writableFolder) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(children, key = { it.id }) { category ->
                        SuggestionChip({ folder = category.id; selection = emptySet() },
                            label = { Text(category.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            icon = { Icon(Icons.Default.Folder, null, Modifier.size(16.dp)) },
                            modifier = Modifier.widthIn(max = 180.dp).heightIn(min = 44.dp))
                    }
                    if (canManage && writableFolder) {
                        if (current != null && !current.isBuiltIn) item {
                            SuggestionChip({ editFolder = current; showFolder = true }, { Text("管理子分类") },
                                modifier = Modifier.heightIn(min = 44.dp))
                        }
                        item {
                            SuggestionChip({ editFolder = null; showFolder = true }, { Text("+ 新建子分类") },
                                modifier = Modifier.heightIn(min = 44.dp))
                        }
                    }
                }
            }
            if (visible.isEmpty()) Text(if (collectibles) "没有符合条件的解锁记录。" else "没有符合条件的图片。",
                Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(132.dp), Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalItemSpacing = 8.dp) {
                items(visible, key = { it.id }) { image ->
                    val picked = image.id in selection
                    Box {
                        Surface(shape = MaterialTheme.shapes.medium,
                            color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.clip(MaterialTheme.shapes.medium).semantics { if (managing) selected = picked }
                                .combinedClickable(
                                    onClickLabel = if (managing) "选择图片" else "打开图片",
                                    onLongClickLabel = if (canManage) "图片操作" else null,
                                    onClick = {
                                        when {
                                            collectibles -> previewImage = image.id
                                            managing -> selection = toggle(selection, image.id)
                                            else -> selectedImage = image.id
                                        }
                                    }, onLongClick = if (canManage) ({ quickMenu = image.id }) else null)) {
                            Column {
                                Box {
                                    GalleryArt(image, model.gallery.storage,
                                        Modifier.fillMaxWidth().aspectRatio(image.aspect.coerceIn(.6f, 1.8f)))
                                    if (picked) Surface(Modifier.align(Alignment.TopEnd).padding(6.dp),
                                        color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.small) {
                                        Icon(Icons.Default.Check, null, Modifier.padding(4.dp).size(16.dp))
                                    }
                                }
                                Text(image.title, Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        DropdownMenu(quickMenu == image.id, { quickMenu = null }) {
                            DropdownMenuItem(text = { Text("选择图片") }, onClick = {
                                managing = true
                                selection = selection + image.id
                                quickMenu = null
                            })
                            if (image.sourceType != GallerySource.BUILTIN_ASSET.name) DropdownMenuItem(
                                text = { Text("删除图片", color = MaterialTheme.colorScheme.error) },
                                onClick = { quickMenu = null; deleteOne = image }, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
    scoped.find { it.id == selectedImage }?.let { image ->
        GalleryEditor(image, categories.filter { it.worldId == null || it.worldId == image.worldId },
            categoryIds[image.id].orEmpty(), target, targetId, model,
            canAssignWorld = image.worldId == null && !image.isInPublicPool, onDelete = { deleteOne = it },
            onPreview = { previewImage = image.id }, onClose = { selectedImage = null })
    }
    scoped.find { it.id == previewImage }?.let { GalleryPreview(it, model.gallery.storage) { previewImage = null } }
    if (importMenu) AlertDialog(
        onDismissRequest = { importMenu = false }, title = { Text(if (publicPool) "导入到公共池" else "导入图片") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GalleryChoice("一级分类", importRoot, galleryRoots(writableCategories)) {
                    importRoot = it
                    importPath = null
                    importCategories = arrayListOf()
                }
                val importChoices = (writableCategories + importPath?.let(byCategory::galleryPath).orEmpty()).distinctBy { it.id }
                GallerySubcategories(importChoices, importRoot, importCategories.toSet(),
                    { importCategories = ArrayList(it) }, model, world, publicPool, importPath ?: importRoot)
                TextButton({ importMenu = false; picker.launch(arrayOf("image/*")) }) { Text("相册多选") }
                TextButton({ importMenu = false; tree.launch(null) }) { Text("导入文件夹") }
                TextButton({ importMenu = false; zip.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("导入 ZIP 图包") }
                TextButton({ importMenu = false; showUrl = true }) { Text("从图片地址导入") }
            }
        }, confirmButton = { TextButton({ importMenu = false }) { Text("取消") } },
    )
    if (showUrl) GalleryNameDialog("导入图片地址", "HTTPS 图片地址", "", { showUrl = false }) { url ->
        model.run(onSuccess = { showUrl = false; showImportedImages() }) {
            model.gallery.importUrl(url, importDestination(), world, publicPool, explicitImportCategories())
            model.status.value = "图片已导入"
        }
    }
    if (showFolder && destination != null) GalleryFolderDialog(destination, world, editFolder, model, publicPool) { showFolder = false }
    batch?.let { action -> GalleryBatchDialog(action, chosen, categories, model, onClose = { batch = null },
        onSaved = { selection = emptySet(); managing = false; batch = null }) }
    deleteOne?.let { image ->
        GalleryBatchDialog(GalleryBatchAction.DELETE, listOf(image), categories, model, onClose = { deleteOne = null },
            onSaved = { selection = selection - image.id; selectedImage = null; deleteOne = null })
    }
}

internal fun toggle(values: Set<String>, value: String): Set<String> = if (value in values) values - value else values + value
