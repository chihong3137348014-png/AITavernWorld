package com.aitavern.world.presentation.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.GalleryTarget
import com.aitavern.world.data.entity.availableIn
import com.aitavern.world.domain.engine.gallery.IllustrationKind
import com.aitavern.world.presentation.ui.library.*
import com.aitavern.world.presentation.viewmodel.GalleryViewModel

internal data class GalleryReplyContext(val model: GalleryViewModel, val entries: List<AttachedIllustration>)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GalleryInline(attachment: AttachedIllustration, model: GalleryViewModel, streaming: Boolean,
    world: String?) {
    var expanded by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var replace by remember { mutableStateOf(false) }
    var bind by remember { mutableStateOf(false) }
    val image = attachment.image
    val row = attachment.record
    val appearance = remember(row.messageId, row.paragraphKey) { MutableTransitionState(!streaming).apply { targetState = true } }
    AnimatedVisibility(visibleState = appearance) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).combinedClickable(onClick = { expanded = true },
                onLongClick = if (streaming) null else ({ menu = true }))) {
                GalleryInlineArt(image, model.gallery.storage)
                val kind = IllustrationKind.entries.firstOrNull { it.name == row.triggerType }?.label ?: "插画"
                Text("$kind · ${row.caption ?: image.title}", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("更换这张配图") }, onClick = { menu = false; replace = true })
                DropdownMenuItem(text = { Text("移除这张配图") }, onClick = {
                    menu = false; model.run { model.gallery.changeIllustration(row, null) }
                })
                DropdownMenuItem(text = { Text("设为角色或地点的默认图") }, onClick = { menu = false; bind = true })
            }
        }
    }
    if (expanded) GalleryPreview(image, model.gallery.storage) { expanded = false }
    if (replace) {
        val images by model.images.collectAsState()
        var selected by remember { mutableStateOf("") }
        val options = images.filter { it.availableIn(world) }
        AlertDialog(onDismissRequest = { replace = false }, title = { Text("更换此段配图") }, text = {
            GalleryChoice("图片", selected, options.map { it.id to it.title }) { selected = it }
        }, confirmButton = { TextButton({ model.run({ replace = false }) {
            model.gallery.changeIllustration(row, requireNotNull(options.find { it.id == selected }))
        } }, enabled = selected.isNotBlank()) { Text("更换") } }, dismissButton = { TextButton({ replace = false }) { Text("取消") } })
    }
    if (bind) GalleryTargetPicker(image, world,
        if (row.triggerType == IllustrationKind.SCENE.name ||
            row.triggerType == IllustrationKind.AI_CALL.name && row.targetId == "bg") GalleryTarget.LOCATION else GalleryTarget.CHARACTER,
        row.targetId.takeUnless { row.triggerType == IllustrationKind.AI_CALL.name }, model) { bind = false }
}
