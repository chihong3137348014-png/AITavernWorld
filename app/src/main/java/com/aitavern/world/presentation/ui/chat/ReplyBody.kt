package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.data.repository.CardScriptTarget
import com.aitavern.world.domain.engine.gallery.GalleryParagraph
import com.aitavern.world.domain.engine.gallery.GalleryParagraphs
import com.aitavern.world.domain.engine.worldstate.ItemTextLink
import com.aitavern.world.domain.model.MessageRole
import com.aitavern.world.domain.model.ReplyDisplay
import com.aitavern.world.domain.model.ReplyDisplaySettings
import com.aitavern.world.domain.model.StRegexScript
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ReplyBody(
    content: String, settings: ReplyDisplaySettings, fontSize: Int, relaxed: Boolean,
    links: List<ItemTextLink> = emptyList(), raw: String = content,
    scripts: List<StRegexScript> = emptyList(), depth: Int? = null,
    role: MessageRole = MessageRole.ASSISTANT, streaming: Boolean = false,
    onItem: (String) -> Unit = {},
    duoRules: List<StRegexScript> = emptyList(),
    onChoice: ((String) -> Unit)? = null,
    specialFormats: Boolean = false,
    onFormatAction: ((String) -> Unit)? = null,
    cardTarget: CardScriptTarget? = null,
    onCardDraft: ((String) -> Unit)? = null,
    gallery: GalleryReplyContext? = null,
    galleryWorld: String? = null,
) {
    val user = role == MessageRole.USER
    val nativeDuoRules = if (user) emptyList() else duoRules
    val effectiveSettings = if (user) remember { ReplyDisplaySettings() } else settings
    val filtered = remember(content, effectiveSettings, streaming) { ReplyDisplay.render(content, effectiveSettings, streaming) }
    var rewritten by remember(if (streaming) null else content, scripts, nativeDuoRules, effectiveSettings, depth, role, streaming, specialFormats) {
        mutableStateOf<StReplyDisplay?>(null)
    }
    val useRules = scripts.isNotEmpty() || nativeDuoRules.isNotEmpty() || specialFormats
    if (useRules) LaunchedEffect(filtered, scripts, nativeDuoRules, effectiveSettings, role, depth, streaming, specialFormats) {
        rewritten = withContext(Dispatchers.Default) {
            try {
                StReplyDisplay.render(filtered, effectiveSettings, scripts, role, depth, streaming, nativeDuoRules, specialFormats)
            } catch (_: StackOverflowError) {
                StReplyDisplay.plain(filtered, streaming, role == MessageRole.ASSISTANT)
            }
        }
    }
    val result = if (!useRules) remember(filtered, streaming, role) {
        StReplyDisplay.plain(filtered, streaming, role == MessageRole.ASSISTANT)
    } else rewritten
    var original by remember(raw) { mutableStateOf(false) }
    val originalLabel = if (user) "原始行动" else "原始回复"
    if (result == null) {
        Text("正在整理回复…", style = MaterialTheme.typography.bodySmall)
        return
    }
    var hasBody = false
    val savedArt = gallery?.entries?.groupBy { it.record.paragraphKey }.orEmpty()
    val paragraphs = remember(result.parts, savedArt.isNotEmpty()) {
        if (savedArt.isEmpty()) emptyList() else result.storyParagraphs()
    }
    val currentKeys = remember(paragraphs) { paragraphs.map { it.key }.toSet() }
    val findMovedArt = !streaming && (depth ?: 0) > 0 && useRules && savedArt.keys.any { it !in currentKeys }
    var baseParagraphs by remember(filtered, effectiveSettings, scripts, nativeDuoRules, role, specialFormats) {
        mutableStateOf<List<GalleryParagraph>>(emptyList())
    }
    if (findMovedArt) LaunchedEffect(filtered, effectiveSettings, scripts, nativeDuoRules, role, specialFormats) {
        baseParagraphs = withContext(Dispatchers.Default) {
            try {
                StReplyDisplay.render(filtered, effectiveSettings, scripts, role, 0, false, nativeDuoRules, specialFormats).storyParagraphs()
            } catch (_: StackOverflowError) { emptyList() }
        }
    }
    val paragraphArt = if (findMovedArt && GalleryParagraphs.sameLayout(baseParagraphs, paragraphs)) buildMap {
        putAll(savedArt)
        for (base in baseParagraphs) {
            if (base.key !in currentKeys) savedArt[base.key]?.let { putIfAbsent(paragraphs[base.index].key, it) }
        }
    } else savedArt
    val illustrated = remember(paragraphs) { paragraphs.groupBy { it.block } }
    var storyBlock = -1
    for ((index, part) in result.parts.withIndex()) key(index) { when (part) {
        is ReplyPart.Text -> {
            storyBlock++
            if (part.value.isNotBlank()) {
                hasBody = true
                val blockParagraphs = illustrated[storyBlock].orEmpty()
                if (gallery != null && blockParagraphs.any { it.key in paragraphArt }) {
                    blockParagraphs.forEach { paragraph ->
                        StoryItemText(paragraph.text, fontSize, relaxed, links, streaming = streaming, onItem = onItem)
                        paragraphArt[paragraph.key].orEmpty().sortedBy { it.record.slot }.forEach { attached ->
                            key(attached.record.paragraphKey, attached.record.slot, attached.image.id) {
                                GalleryInline(attached, gallery.model, streaming, galleryWorld)
                            }
                        }
                    }
                } else StoryItemText(part.value, fontSize, relaxed, if (user) emptyList() else links, streaming = streaming, onItem = onItem)
            }
        }
        is ReplyPart.Panel -> {
            hasBody = true
            val html = part.html
            if (html == null) Text("卡片界面尚未闭合，可查看原始回复。", style = MaterialTheme.typography.bodySmall)
            else {
                val personPanel = remember(html) { listOf("人物面板", "character-panel", "people-panel", "person-panel")
                    .any { html.contains(it, ignoreCase = true) } }
                var expanded by remember(html) { mutableStateOf(true) }
                if (personPanel) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起人物面板" else "展开人物面板") }
                if (expanded) {
                    if (cardTarget != null && !streaming && remember(html) { hasCardScript(html) }) {
                        val templates = remember(scripts, duoRules) {
                            (scripts + duoRules).filter { !it.disabled && hasCardScript(it.replaceString) }.map { it.replaceString }.distinct()
                        }
                        key(html, cardTarget, templates) {
                            InlineCardScript(html, templates, cardTarget, onCardDraft, onChoice)
                        }
                    } else InlineCardHtml(html, onChoice)
                }
            }
        }
        is ReplyPart.Image -> {
            hasBody = true
            RemoteReplyImage(part.url, part.alt, autoLoad = true)
        }
        is ReplyPart.Status -> {
            hasBody = true
            WentianliHudCard(part.value)
        }
        is ReplyPart.Scene -> {
            hasBody = true
            SceneCardView(part.value)
        }
        is ReplyPart.Action -> {
            hasBody = true
            SchoolActionCard(part.value)
        }
        is ReplyPart.Duo -> {
            hasBody = true
            DuoPanelView(part, onChoice)
        }
        is ReplyPart.Choices -> {
            hasBody = true
            Text("剧情选项", style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                part.values.forEach { choice ->
                    if (onChoice == null) TierHighlightedText(choice, style = MaterialTheme.typography.bodyMedium)
                    else OutlinedButton(onClick = { onChoice(choice) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        TierHighlightedText(choice, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        is ReplyPart.Special -> {
            hasBody = true
            SpecialFormatReply(part.value, onFormatAction)
        }
    } }
    if (streaming) {
        if (!hasBody) Text(if (content.isNotEmpty()) "正在整理回复，等待正文…" else "正在等待世界的回应…",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (!hasBody && (result.hiddenSections > 0 || result.changed)) {
        Text("本段内容已隐藏，可查看$originalLabel。", style = MaterialTheme.typography.bodyMedium)
    }
    if (result.hiddenSections > 0 || result.changed) {
        TextButton(onClick = { original = true }, contentPadding = PaddingValues(0.dp)) {
            Text(if (result.hiddenSections > 0) "已收起 ${result.hiddenSections} 段 · 查看$originalLabel" else "查看$originalLabel")
        }
        if (result.unclosed) Text("隐藏标记尚未闭合，正文可能仍在${originalLabel}中。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (original) Dialog(onDismissRequest = { original = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("$originalLabel（含隐藏内容）", style = MaterialTheme.typography.titleLarge)
                SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Text(raw) }
                TextButton(onClick = { original = false }, modifier = Modifier.fillMaxWidth()) { Text("回到正文") }
            }
        }
    }
}

private fun StReplyDisplay.storyParagraphs() = GalleryParagraphs.split(parts.filterIsInstance<ReplyPart.Text>().map { it.value }, complete = true)
