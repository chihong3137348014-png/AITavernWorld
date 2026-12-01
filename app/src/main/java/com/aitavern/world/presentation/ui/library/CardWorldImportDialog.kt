package com.aitavern.world.presentation.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardWorldImportDialog(model: LibraryViewModel, onOpen: (String, String) -> Unit) {
    val candidate by model.cardDraft.collectAsState()
    val busy by model.busy.collectAsState()
    val imported by model.importedCardWorld.collectAsState()
    LaunchedEffect(imported) {
        imported?.let { world ->
            model.importedCardWorld.value = null
            onOpen(world.worldId, world.branchId)
        }
    }
    val draft = candidate ?: return
    var name by rememberSaveable(draft.card.id) { mutableStateOf(draft.card.name) }
    var background by rememberSaveable(draft.card.id) { mutableStateOf(draft.setting.background) }
    var rules by rememberSaveable(draft.card.id) { mutableStateOf(draft.setting.rules) }
    var initial by rememberSaveable(draft.card.id) { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = { if (!busy) model.cardDraft.value = null },
        title = { Text("确认导入世界") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(draft.notice, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("世界名称") }, singleLine = true, enabled = !busy)
                OutlinedTextField(background, { background = it }, Modifier.fillMaxWidth(), label = { Text("世界背景") }, minLines = 3, enabled = !busy)
                OutlinedTextField(rules, { rules = it }, Modifier.fillMaxWidth(), label = { Text("核心规则") }, minLines = 2, enabled = !busy)
                val names = (draft.setting.people + draft.setting.places).map { it.name }.filter(String::isNotBlank)
                if (names.isNotEmpty()) {
                    FilterChip(initial, { initial = !initial }, label = { Text("导入提炼的人物和地点") }, enabled = !busy)
                    if (initial) Text(names.joinToString("、"), style = MaterialTheme.typography.bodySmall)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button({ model.confirmCardImport(name, background, rules, initial) }, enabled = name.isNotBlank() && !busy) { Text("创建世界") } },
        dismissButton = { TextButton({ model.cardDraft.value = null }, enabled = !busy) { Text("取消") } },
    )
}
