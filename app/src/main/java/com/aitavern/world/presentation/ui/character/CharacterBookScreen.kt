package com.aitavern.world.presentation.ui.character

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.presentation.viewmodel.CharacterViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterBookScreen(id: String, onBack: () -> Unit, model: CharacterViewModel = hiltViewModel()) {
    val character by model.currentCharacter.collectAsState()
    LaunchedEffect(id) { model.loadCharacter(id) }
    val entries = remember(character) { runCatching { character?.let { STCharacterBookConverter.convert(it, "preview") }.orEmpty() } }
    var selected by remember(id) { mutableStateOf<String?>(null) }
    val entry = entries.getOrNull()?.firstOrNull { it.id == selected }
    fun back() { if (selected != null) selected = null else onBack() }
    BackHandler { back() }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.LILAC, title = { Text(entry?.name ?: "${character?.name.orEmpty()} · 资料条目") },
        navigationIcon = { IconButton(onClick = { back() }) { Icon(Icons.Default.ArrowBack, "返回") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (entries.isFailure) item { Text(entries.exceptionOrNull()?.message ?: "资料读取失败", color = MaterialTheme.colorScheme.error) }
            if (entry != null) {
                item { Text(if (entry.isEnabled) "已启用的原始资料" else "原卡中已停用，归档后仍保留") }
                item { Text(entry.content.ifBlank { "内容为空" }) }
                item { Text("关键词：${entry.keys}", style = MaterialTheme.typography.bodySmall) }
                item { Text("原始规则保存在资料中，加入世界后按规则扫描。", style = MaterialTheme.typography.bodySmall) }
            } else {
                item { Text("每份人物档案可以包含多条资料，点开查看完整原文。") }
                items(entries.getOrNull().orEmpty(), key = { it.id }) { item -> OutlinedCard(onClick = { selected = item.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) { Text(item.name); Text(if (item.isEnabled) "查看原文" else "已停用 · 原文保留", style = MaterialTheme.typography.bodySmall) }
                } }
            }
        }
    }
}
