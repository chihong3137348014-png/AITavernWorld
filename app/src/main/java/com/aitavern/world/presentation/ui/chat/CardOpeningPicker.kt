package com.aitavern.world.presentation.ui.chat

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.data.repository.CardOpening
import com.aitavern.world.data.repository.CardWorldRepository
import com.aitavern.world.domain.model.ReplyDisplaySettings
import com.aitavern.world.domain.model.StRegexScript

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardOpeningPicker(
    name: String, user: String, openings: List<CardOpening>, rules: List<StRegexScript>,
    settings: ReplyDisplaySettings, busy: Boolean, onStart: (Int) -> Unit, onClose: () -> Unit,
    openDedicatedPage: Boolean = false,
) {
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var dedicated by rememberSaveable { mutableStateOf(openDedicatedPage) }
    val listState = key(selected, dedicated) { rememberLazyListState() }
    val labels = remember(openings, rules) {
        val rule = rules.firstOrNull(SceneCard::hostRule)
        openings.map { entry ->
            val characterName = entry.source.substringAfter(SceneCard.OPEN, "").substringBefore(SceneCard.CLOSE)
                .takeIf { it.isNotBlank() }?.let { SceneCard.read(it, rule)?.character }.orEmpty()
            if (characterName.isEmpty()) entry.title else "${entry.title} · $characterName"
        }
    }
    val current = selected?.let(openings::getOrNull)
    fun back() {
        if (busy) return
        if (current != null) selected = null else if (dedicated) dedicated = false else onClose()
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(horizontal = 12.dp),
            shape = MaterialTheme.shapes.extraLarge) {
            Column {
                SubpageToolbar(accent = TideAccent.MINT,
                    title = { Text(if (dedicated) name else "选择开场白") },
                    navigationIcon = { TextButton(onClick = ::back, enabled = !busy) { Text("返回") } },
                )
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (current == null) {
                        if (dedicated) item {
                            Text(openings.firstOrNull { it.customPage }?.source.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge)
                        }
                        itemsIndexed(openings, key = { index, _ -> index }) { index, entry ->
                            if (!dedicated || !entry.customPage) OutlinedCard(onClick = {
                                if (entry.customPage) dedicated = true else selected = index
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text(labels[index], Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else item {
                        Text(current.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        val preview = remember(current, user, name) {
                            CardWorldRepository.renderOpening(current.source, user, name)
                        }
                        ReplyBody(preview, settings, 17, true, scripts = rules, depth = 0)
                    }
                }
                if (current != null) Button(onClick = { selected?.let(onStart) }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) {
                    Text(if (busy) "正在保存开场…" else "使用这个开场")
                }
            }
        }
    }
}
