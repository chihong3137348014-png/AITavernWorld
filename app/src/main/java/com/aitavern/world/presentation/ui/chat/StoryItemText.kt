package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.aitavern.world.domain.engine.worldstate.StoryItemLinks
import com.aitavern.world.domain.engine.worldstate.ItemTextLink
import com.aitavern.world.domain.model.DialogueSpeech
import com.aitavern.world.presentation.ui.common.rememberTierRendering
import com.aitavern.world.presentation.ui.common.rememberTierText
import com.aitavern.world.presentation.ui.common.LocalTierHighlighter

internal val LocalDialogueSpeakers = staticCompositionLocalOf<Set<String>> { emptySet() }

@Composable
fun StoryItemText(text: String, fontSize: Int, relaxed: Boolean, links: List<ItemTextLink>,
    modifier: Modifier = Modifier, streaming: Boolean = false, onItem: (String) -> Unit) {
    val rich = rememberTierText(text, streaming)
    val visible = rich.text
    val highlighter = LocalTierHighlighter.current
    val visibleLinks = remember(highlighter, links) { links.map { it.copy(name = highlighter.plainText(it.name)) } }
    val ranges = remember(visible, visibleLinks) { StoryItemLinks.ranges(visible, visibleLinks) }
    val speakers = LocalDialogueSpeakers.current
    val dialogue = remember(visible, speakers) { DialogueSpeech.displayRanges(visible, speakers) }
    val colors = MaterialTheme.colorScheme
    val linkColor = colors.primary
    val dialogueColor = colors.onSecondaryContainer
    val dialogueBackground = colors.secondaryContainer
    val rendering = rememberTierRendering(rich, colors.onSurface)
    val annotated = remember(visible, ranges, dialogue, linkColor, dialogueColor, dialogueBackground, rendering) { buildAnnotatedString {
        append(visible)
        for (range in dialogue) {
            addStyle(SpanStyle(color = dialogueColor, background = dialogueBackground, fontWeight = FontWeight.Bold),
                range.start, range.endExclusive)
        }
        for (range in ranges) {
            addStringAnnotation("item", range.key, range.start, range.end)
            addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), range.start, range.end)
        }
        rendering.addTo(this)
    } }
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = fontSize.sp,
        lineHeight = (fontSize * if (relaxed) 1.85f else 1.55f).sp, color = colors.onSurface)
    SelectionContainer {
        if (ranges.isEmpty()) Text(annotated, modifier, style = style)
        else ClickableText(annotated, modifier, style = style, onClick = { offset ->
            annotated.getStringAnnotations("item", offset, offset).firstOrNull()?.let { onItem(it.item) }
        })
    }
}
