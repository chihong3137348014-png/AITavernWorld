package com.aitavern.world.presentation.ui.common

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Native decorative landscape: no external assets or loading dependency. */
@Composable
fun WorldLandscape(modifier: Modifier = Modifier, seed: Int = 0) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).background(Brush.verticalGradient(
        listOf(colors.primaryContainer, colors.secondaryContainer)))) {
        val variant = (seed and Int.MAX_VALUE) % 3
        drawCircle(colors.tertiary.copy(alpha = .32f), size.minDimension * .16f,
            Offset(size.width * (.68f + variant * .06f), size.height * .27f))
        // Small fixed stars and layered hills keep covers crisp at thumbnail size.
        for (i in 0..6) {
            val x = size.width * (.09f + i * .13f)
            val y = size.height * (.14f + ((i + variant) % 3) * .09f)
            drawCircle(colors.onPrimaryContainer.copy(alpha = .18f), 1.2.dp.toPx(), Offset(x, y))
        }
        val far = Path().apply {
            moveTo(0f, size.height * .73f)
            cubicTo(size.width * .25f, size.height * .24f, size.width * .5f, size.height * .91f, size.width, size.height * .5f)
            lineTo(size.width, size.height); lineTo(0f, size.height); close()
        }
        drawPath(far, colors.primary.copy(alpha = .16f))
        val near = Path().apply {
            moveTo(0f, size.height * .87f)
            cubicTo(size.width * .35f, size.height * .55f, size.width * .7f, size.height * .95f, size.width, size.height * .76f)
            lineTo(size.width, size.height); lineTo(0f, size.height); close()
        }
        drawPath(near, colors.primary.copy(alpha = .24f))
        val trail = Path().apply {
            moveTo(size.width * .43f, size.height)
            cubicTo(size.width * .72f, size.height * .84f, size.width * .33f,
                size.height * .83f, size.width * .61f, size.height * .71f)
            cubicTo(size.width * .43f, size.height * .83f, size.width * .88f,
                size.height * .86f, size.width * .61f, size.height)
            close()
        }
        drawPath(trail, colors.surface.copy(alpha = .42f))
    }
}

@Composable
fun SectionHeading(title: String, detail: String?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun StoryEmptyState(icon: ImageVector, title: String, description: String,
                    modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(icon, null, Modifier.padding(20.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(description, style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.invoke()
    }
}
