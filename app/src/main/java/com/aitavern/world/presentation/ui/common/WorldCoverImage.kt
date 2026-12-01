package com.aitavern.world.presentation.ui.common

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberWorldCover(path: String?): State<ImageBitmap?> = produceState<ImageBitmap?>(null, path) {
    value = null
    if (path != null) value = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1024) inSampleSize *= 2
            }
            BitmapFactory.decodeFile(path, options)?.asImageBitmap()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }
}

@Composable
fun WorldCoverImage(path: String?, worldName: String, modifier: Modifier = Modifier, seed: Int = 0,
                    contentScale: ContentScale = ContentScale.Crop) {
    val image by rememberWorldCover(path)
    if (image != null) Image(image!!, "${worldName}的封面", modifier, contentScale = contentScale)
    else WorldLandscape(modifier, seed = seed)
}

@Composable
internal fun ShelfCover(path: String?, worldName: String, seed: Int, modifier: Modifier = Modifier) {
    val image by rememberWorldCover(path)
    val cover = image
    if (cover == null) {
        WorldLandscape(modifier, seed)
        return
    }
    val aspectRatio = cover.width.toFloat() / cover.height
    val keepWholeImage = aspectRatio < .52f || aspectRatio > 1.15f
    Box(modifier) {
        if (keepWholeImage) Image(cover, null, Modifier.matchParentSize().blur(18.dp),
            alpha = .36f, contentScale = ContentScale.Crop)
        Image(cover, "${worldName}的封面", Modifier.matchParentSize(),
            contentScale = if (keepWholeImage) ContentScale.Fit else ContentScale.Crop)
    }
}

internal const val DEFAULT_WORLD_BACKGROUND_OPACITY = .24f

@Composable
internal fun WorldCoverBackdrop(path: String?, opacity: Float, modifier: Modifier = Modifier, immersive: Boolean = false) {
    val background = MaterialTheme.colorScheme.background
    val useCover = immersive && path != null && opacity > 0f
    Box(modifier.background(if (useCover) TideCoverInk else background)) {
        val image by rememberWorldCover(path)
        // Apply a single reading wash across the image so text can sit directly on it.
        val limit = if (background.luminance() > .5f) .42f else .28f
        val strength = opacity.coerceIn(0f, 1f)
        val visible = when {
            useCover -> strength * (2f - strength)
            else -> limit * strength * (2f - strength)
        }
        image?.let {
            if (visible > 0f) Image(it, null, Modifier.matchParentSize(), alpha = visible,
                contentScale = ContentScale.Crop)
        }
        if (useCover) Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to TideCoverInk.copy(alpha = .88f), .32f to TideCoverInk.copy(alpha = .65f),
            .58f to Color.Transparent, 1f to TideCoverInk.copy(alpha = .82f),
        )))
    }
}

@Composable
internal fun WorldBackgroundDialog(
    path: String, opacity: Float, onClose: () -> Unit, onSave: (Float) -> Unit, immersive: Boolean = false,
) {
    var preview by rememberSaveable(path) { mutableFloatStateOf(opacity) }
    AlertDialog(onDismissRequest = onClose, title = { Text("封面背景") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    WorldCoverBackdrop(path, preview, Modifier.matchParentSize(), immersive)
                }
                Text("封面可见度 ${(preview * 100 + .5f).toInt()}%")
                Slider(value = preview, onValueChange = { preview = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(preview); onClose() }) { Text("保存背景") } },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } })
}
