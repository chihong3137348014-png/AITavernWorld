package com.aitavern.world.presentation.ui.character

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.GalleryCategoryEntity
import com.aitavern.world.data.entity.GalleryImageEntity
import com.aitavern.world.presentation.ui.common.ShelfSearch
import com.aitavern.world.presentation.ui.library.GalleryArt
import com.aitavern.world.presentation.ui.library.GalleryPreview
import com.aitavern.world.presentation.ui.library.categoryChoices
import com.aitavern.world.presentation.ui.library.toggle
import com.aitavern.world.presentation.viewmodel.CharacterViewModel

internal enum class CharacterGalleryPickerMode { BIND, COVER, BOUND_COVER }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CharacterGallery(
    id: String, images: List<GalleryImageEntity>, memberships: Map<String, List<String>>,
    boundCategories: List<Pair<String, String>>, model: CharacterViewModel, onAdd: () -> Unit,
) {
    val feedback by model.galleryFeedback.collectAsState()
    val busy by model.galleryBusy.collectAsState()
    val savingCover by model.savingCover.collectAsState()
    var preview by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<String?>(null) }
    var unbindCategory by remember { mutableStateOf<Pair<String, String>?>(null) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("专属图库（${images.size}）", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onAdd, enabled = !busy) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("添加")
                }
            }
            if (boundCategories.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(boundCategories, key = { it.first }) { category ->
                    SuggestionChip({ unbindCategory = category }, label = {
                        Text(category.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }, modifier = Modifier.widthIn(max = 180.dp).heightIn(min = 44.dp))
                }
            }
            if (images.isEmpty()) Text("可绑定图片或整个子分类。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (images.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(images, key = { it.id }) { image ->
                    val labels = memberships[image.id].orEmpty()
                    Column(Modifier.width(112.dp)) {
                        GalleryArt(image, model.gallery.storage,
                            Modifier.fillMaxWidth().height(108.dp).clip(MaterialTheme.shapes.medium)
                                .combinedClickable(onClickLabel = "查看大图", onLongClickLabel = "图片操作",
                                    onLongClick = { menu = image.id }, onClick = { preview = image.id }), crop = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(image.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (labels.isNotEmpty()) Text(labels.joinToString(" / "), style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box {
                                IconButton({ menu = image.id }, modifier = Modifier.size(44.dp)) { Icon(Icons.Default.MoreVert, "图片操作") }
                                DropdownMenu(menu == image.id, { menu = null }) {
                                    DropdownMenuItem(text = { Text("设为封面") }, onClick = {
                                        menu = null
                                        model.setGalleryCover(id, image)
                                    }, enabled = !savingCover)
                                    DropdownMenuItem(text = { Text("解除绑定") }, onClick = {
                                        menu = null
                                        model.unbindGalleryImage(id, image.id)
                                    }, enabled = !busy)
                                }
                            }
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
    images.find { it.id == preview }?.let { GalleryPreview(it, model.gallery.storage) { preview = null } }
    unbindCategory?.let { (category, label) ->
        AlertDialog(onDismissRequest = { unbindCategory = null }, title = { Text("解除子分类绑定？") },
            text = { Text("解除「$label」。单独绑定的图片及原图库文件将保留。") },
            confirmButton = { TextButton({ model.unbindGalleryCategory(id, category); unbindCategory = null }, enabled = !busy) {
                Text("解除绑定")
            } }, dismissButton = { TextButton({ unbindCategory = null }) { Text("取消") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CharacterGalleryPicker(
    mode: CharacterGalleryPickerMode, images: List<GalleryImageEntity>, categories: List<GalleryCategoryEntity>,
    memberships: Map<String, List<String>>, model: CharacterViewModel,
    onBind: (Set<String>, Set<String>) -> Unit, onCover: (GalleryImageEntity) -> Unit, onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var byCategory by remember { mutableStateOf(false) }
    var selectedImages by remember { mutableStateOf(emptySet<String>()) }
    var selectedCategories by remember { mutableStateOf(emptySet<String>()) }
    val busy by model.galleryBusy.collectAsState()
    val saving by model.savingCover.collectAsState()
    val feedback by (if (mode == CharacterGalleryPickerMode.BIND) model.galleryFeedback else model.coverFeedback).collectAsState()
    val binding = mode == CharacterGalleryPickerMode.BIND
    val choices = remember(categories) { categoryChoices(categories, subcategoriesOnly = true) }
    val matchingCategories = choices.filter { it.second.contains(query.trim(), true) }
    val matchingImages = images.filter { image ->
        image.title.contains(query.trim(), true) || memberships[image.id].orEmpty().any { it.contains(query.trim(), true) }
    }
    val title = when (mode) {
        CharacterGalleryPickerMode.BIND -> "添加到专属图库"
        CharacterGalleryPickerMode.COVER -> "从图库选封面"
        CharacterGalleryPickerMode.BOUND_COVER -> "从专属图库选封面"
    }
    AlertDialog(onDismissRequest = { if (!busy && !saving) onClose() }, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (binding) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(!byCategory, { byCategory = false }, { Text("图片") })
                FilterChip(byCategory, { byCategory = true }, { Text("整个子分类") })
            }
            ShelfSearch(query, { query = it }, if (byCategory) "查找子分类" else "查找图片")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                if (byCategory) {
                    if (matchingCategories.isEmpty()) item { Text("没有符合条件的子分类。", Modifier.padding(vertical = 8.dp)) }
                    items(matchingCategories, key = { it.first }) { (id, name) ->
                        TextButton({ selectedCategories = toggle(selectedCategories, id) }, Modifier.fillMaxWidth(), enabled = !busy) {
                            Checkbox(id in selectedCategories, null)
                            Text(name, Modifier.weight(1f).padding(start = 8.dp))
                        }
                    }
                } else {
                    if (matchingImages.isEmpty()) item { Text("没有符合条件的图片。", Modifier.padding(vertical = 8.dp)) }
                    items(matchingImages, key = { it.id }) { image ->
                        TextButton({
                            if (binding) selectedImages = toggle(selectedImages, image.id) else onCover(image)
                        }, Modifier.fillMaxWidth(), enabled = !busy && !saving) {
                            GalleryArt(image, model.gallery.storage,
                                Modifier.size(42.dp).clip(MaterialTheme.shapes.small), crop = true)
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(image.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val subtitle = memberships[image.id].orEmpty().joinToString(" / ")
                                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (binding) Checkbox(image.id in selectedImages, null)
                        }
                    }
                }
            }
            if (busy || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }, confirmButton = {
        if (binding) TextButton({ onBind(selectedImages, selectedCategories) },
            enabled = !busy && (selectedImages.isNotEmpty() || selectedCategories.isNotEmpty())) {
            Text("绑定（${selectedImages.size} 张 · ${selectedCategories.size} 个子分类）")
        } else TextButton(onClose, enabled = !saving) { Text("关闭") }
    }, dismissButton = { if (binding) TextButton(onClose, enabled = !busy) { Text("取消") } })
}
