package com.aitavern.world.presentation.ui.world

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.CardCoverEditor
import com.aitavern.world.presentation.ui.common.rememberCoverPicker
import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.SubpagePanel
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.viewmodel.WorldViewModel
import com.aitavern.world.presentation.ui.settings.TierHighlightSettingsScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldEditScreen(worldId: String, model: WorldViewModel, onBindGallery: () -> Unit = {}, onBack: () -> Unit) {
    val world by model.currentWorld.collectAsState()
    val saving by model.savingWorld.collectAsState()
    val error by model.error.collectAsState()
    val original = world?.takeIf { it.id == worldId }
    val covers by model.worldCovers.collectAsState()
    val savingCover by model.savingCover.collectAsState()
    val coverFeedback by model.coverFeedback.collectAsState()
    val chooseCover = rememberCoverPicker({ model.setWorldCover(worldId, it) }, { model.coverFeedback.value = it })
    var name by rememberSaveable(worldId) { mutableStateOf(original?.name.orEmpty()) }
    var background by rememberSaveable(worldId) { mutableStateOf(original?.description.orEmpty()) }
    var rules by rememberSaveable(worldId) { mutableStateOf(original?.rules.orEmpty()) }
    var initialized by rememberSaveable(worldId) { mutableStateOf(original != null) }
    var discard by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showTierRules by rememberSaveable(worldId) { mutableStateOf(false) }
    val backup: com.aitavern.world.presentation.viewmodel.SettingsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val backupBusy by backup.backupBusy.collectAsState()
    val backupStatus by backup.backupStatus.collectAsState()
    com.aitavern.world.presentation.ui.settings.BackupExportDialog(showBackup, { showBackup = false }, backup, worldId)
    if (showTierRules) TierHighlightSettingsScreen(onBack = { showTierRules = false }, worldId = worldId)
    LaunchedEffect(worldId) { if (original == null) model.selectWorld(worldId) }
    LaunchedEffect(original?.id) {
        if (!initialized && original != null) {
            name = original.name; background = original.description; rules = original.rules; initialized = true
        }
    }
    val changed = original != null && (name != original.name || background != original.description || rules != original.rules)
    fun back() { if (!saving) { if (changed) discard = true else onBack() } }
    BackHandler { back() }
    Scaffold(topBar = { SubpageToolbar(title = { Text("编辑世界") }, accent = TideAccent.MINT, navigationIcon = {
        IconButton(onClick = { back() }, enabled = !saving) { Icon(AppIcons.Back, "返回世界档案") }
    }) }, bottomBar = {
        Surface { Column(Modifier.navigationBarsPadding().imePadding().padding(20.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { model.editWorldSettings(worldId, name, background, rules, onBack) },
                enabled = original != null && initialized && name.isNotBlank() && !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(if (saving) "正在保存…" else "保存世界") }
        } }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (original != null) CardCoverEditor(covers[worldId], original.name, savingCover, coverFeedback,
                chooseCover, { model.removeWorldCover(worldId) })
            SubpagePanel(TideAccent.MINT, title = "世界档案") {
                TextButton(onClick = onBindGallery, enabled = original != null && !saving) { Text("关联图库素材") }
                TextButton(onClick = { showTierRules = true }, enabled = original != null && !saving) { Text("品阶高亮") }
                TextButton(onClick = { showBackup = true }, enabled = original != null && !saving && !backupBusy) { Text("备份当前世界") }
                if (backupBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                backupStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(name, { name = it }, label = { Text("世界名称") }, singleLine = true,
                    enabled = !saving, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(background, { background = it }, label = { Text("世界背景") }, minLines = 5,
                    enabled = !saving, modifier = Modifier.fillMaxWidth())
            }
            SubpagePanel(TideAccent.BLUE, title = "规则") {
                OutlinedTextField(rules, { rules = it }, label = { Text("世界规则") }, minLines = 5,
                    enabled = !saving, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("放弃这次修改？") },
        text = { Text("还没有保存到世界档案。") },
        confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
}
