package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.model.QuestNotice
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.CommerceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestScreen(world: String, branch: String?, onBack: () -> Unit, model: CommerceViewModel = hiltViewModel()) {
    val state by model.inventory.collectAsState()
    val active = state.gameplay.quests.active
    var selected by rememberSaveable(world, branch) { mutableStateOf<String?>(null) }
    LaunchedEffect(world, branch) { model.load(world, branch) }
    Scaffold(topBar = {
        SubpageToolbar(accent = TideAccent.APRICOT, title = { Text("任务") }, navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") } })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.branchName.isNotBlank()) item { Text(state.branchName, style = MaterialTheme.typography.labelLarge) }
            if (state.readError != null) item { Text(state.readError.orEmpty(), color = MaterialTheme.colorScheme.error) }
            else if (active.isEmpty()) item { Text("当前存档没有进行中的任务。") }
            items(active.values.toList(), key = { it.key }) { quest ->
                OutlinedCard(onClick = { selected = quest.key }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(quest.title, style = MaterialTheme.typography.titleMedium)
                        Text(quest.objective, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    selected?.let(active::get)?.let { quest ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(quest.title) },
            text = { Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("完成条件", style = MaterialTheme.typography.labelLarge)
                Text(quest.objective)
                Text("发布剧情", style = MaterialTheme.typography.labelLarge)
                Text(quest.announcement)
                if (quest.rewards.isNotEmpty()) {
                    Text("奖励", style = MaterialTheme.typography.labelLarge)
                    quest.rewards.forEach { Text("${it.name} ×${it.quantity}") }
                }
            } }, confirmButton = { TextButton(onClick = { selected = null }) { Text("关闭") } })
    }
}

@Composable
internal fun QuestNoticeCard(notice: QuestNotice, onOpen: (() -> Unit)? = null) {
    val quest = notice.quest
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (notice.completed) "任务完成" else "新任务", style = MaterialTheme.typography.labelLarge)
            Text(quest.title, style = MaterialTheme.typography.titleMedium)
            if (!notice.completed) Text(quest.announcement, style = MaterialTheme.typography.bodyMedium)
            if (notice.completed && quest.rewards.isNotEmpty()) {
                Text(quest.rewards.joinToString(prefix = "奖励已入包 · ") { "${it.name} ×${it.quantity}" },
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (onOpen != null) TextButton(onClick = onOpen) { Text("打开任务") }
        }
    }
}
