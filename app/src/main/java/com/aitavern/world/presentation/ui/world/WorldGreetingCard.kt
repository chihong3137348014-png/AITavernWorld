package com.aitavern.world.presentation.ui.world

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import com.aitavern.world.data.repository.CardOpening
import com.aitavern.world.data.repository.CardWorldRepository
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WorldGreetingCard(openings: List<CardOpening>, index: Int, onSelect: (Int) -> Unit) {
    val opening = openings.getOrNull(index) ?: return
    val colors = MaterialTheme.colorScheme
    val preview by produceState(opening.title, opening) {
        value = opening.title
        value = withContext(Dispatchers.Default) { opening.previewText() }
    }
    var expanded by rememberSaveable(index) { mutableStateOf(false) }
    var overflow by remember(opening) { mutableStateOf(false) }
    val gesture = if (openings.size > 1) Modifier.pointerInput(index, openings.size) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = {
                if (distance <= -40.dp.toPx() && index < openings.lastIndex) onSelect(index + 1)
                if (distance >= 40.dp.toPx() && index > 0) onSelect(index - 1)
            },
            onHorizontalDrag = { _, delta -> distance += delta },
        )
    } else Modifier
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = if (openings.size > 1) 0.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("开场白", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                if (openings.size > 1) {
                    IconButton(onClick = { onSelect(index - 1) }, enabled = index > 0) {
                        Icon(Icons.Default.ChevronLeft, "上一条开场白")
                    }
                    Text("${index + 1} / ${openings.size}", style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = { onSelect(index + 1) }, enabled = index < openings.lastIndex) {
                        Icon(Icons.Default.ChevronRight, "下一条开场白")
                    }
                }
            }
            TierHighlightedText(preview, modifier = gesture.fillMaxWidth().padding(bottom = 12.dp),
                style = MaterialTheme.typography.bodyLarge, maxLines = if (expanded) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis, onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
            if (overflow || expanded) TextButton(onClick = { expanded = !expanded },
                modifier = Modifier.align(Alignment.End)) {
                Text(if (expanded) "收起" else "展开全文")
            }
        }
    }
}

private val greetingScripts = Regex("""(?is)<(script|style)\b[^>]*>.*?</\1\s*>""")
private val greetingFence = Regex("""(?im)^\s*`{3}(?:html)?\s*$""")

private fun CardOpening.previewText(): String {
    val text = CardWorldRepository.overviewText(source)
    if (!htmlPage && !customPage) return text.ifBlank { title }
    return HtmlCompat.fromHtml(text.replace(greetingScripts, "").replace(greetingFence, ""),
        HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim().ifBlank { title }
}
