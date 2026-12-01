package com.aitavern.world.presentation.ui.library

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.data.entity.GalleryImageEntity
import com.aitavern.world.data.repository.GalleryStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun GalleryArt(image: GalleryImageEntity, storage: GalleryStorageManager, modifier: Modifier = Modifier,
    thumbnail: Boolean = true, crop: Boolean = false) {
    val animated = !thumbnail && Build.VERSION.SDK_INT >= 28 && image.mimeType in setOf("image/gif", "image/webp")
    var failed by remember(image.id, thumbnail) { mutableStateOf(false) }
    if (animated && !failed) {
        val ctx = LocalContext.current
        val drawable by produceState<android.graphics.drawable.Drawable?>(null, image.id) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = storage.localFile(image)
                    val source = if (file == null) ImageDecoder.createSource(ctx.assets, "gallery/${image.originalPath}")
                        else ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val ratio = maxOf(info.size.width, info.size.height) / 1600f
                        if (ratio > 1f) decoder.setTargetSize((info.size.width / ratio).toInt().coerceAtLeast(1),
                            (info.size.height / ratio).toInt().coerceAtLeast(1))
                    }
                }.getOrNull()
            }
            failed = value == null
        }
        DisposableEffect(drawable) { onDispose { (drawable as? AnimatedImageDrawable)?.stop() } }
        AndroidView(factory = { ImageView(it) }, modifier = modifier, update = { view ->
            view.contentDescription = image.title
            view.scaleType = if (crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            if (view.drawable !== drawable) { view.setImageDrawable(drawable); (drawable as? AnimatedImageDrawable)?.start() }
        })
        return
    }
    val bitmap by produceState<ImageBitmap?>(null, image.id, image.sha256, thumbnail) {
        value = withContext(Dispatchers.IO) {
            fun decode(useThumbnail: Boolean) = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                storage.open(image, useThumbnail).use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                val limit = if (useThumbnail) 480 else 1600
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= limit) sample *= 2
                storage.open(image, useThumbnail).use { stream ->
                    BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }
            }.getOrNull()
            decode(thumbnail) ?: if (!thumbnail && image.thumbnailPath != null) decode(true) else null
        }
    }
    if (bitmap == null) Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Text(image.title, style = MaterialTheme.typography.labelSmall)
    } else Image(requireNotNull(bitmap), image.title, modifier,
        alignment = if (crop && image.height > image.width) Alignment.TopCenter else Alignment.Center,
        contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
}

internal val GalleryImageEntity.aspect: Float
    get() = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)

@Composable
internal fun GalleryInlineArt(image: GalleryImageEntity, storage: GalleryStorageManager) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, (360.dp * image.aspect).coerceAtLeast(1.dp))
        val height = (width / image.aspect).coerceIn(1.dp, 360.dp)
        GalleryArt(image, storage, Modifier.width(width).height(height), thumbnail = false)
    }
}

@Composable
internal fun GalleryPreview(image: GalleryImageEntity, storage: GalleryStorageManager, onClose: () -> Unit) {
    var zoom by remember(image.id) { mutableFloatStateOf(1f) }
    var offset by remember(image.id) { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(image.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(image.id) {
                    detectTransformGestures { _, pan, factor, _ ->
                        zoom = (zoom * factor).coerceIn(1f, 5f)
                        offset = if (zoom == 1f) Offset.Zero else offset + pan
                    }
                }) {
                    GalleryArt(image, storage, Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y
                    }, thumbnail = false, crop = false)
                }
            }
        }
    }
}
