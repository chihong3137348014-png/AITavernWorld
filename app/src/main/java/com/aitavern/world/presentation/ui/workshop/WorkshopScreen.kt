package com.aitavern.world.presentation.ui.workshop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.WorkshopDraft
import com.aitavern.world.presentation.ui.common.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkshopScreen(onSettings: () -> Unit, onLibrary: (Int) -> Unit,
    onCreateKind: (String) -> Unit, onCreateManualWorld: () -> Unit) {
    val entries = listOf(
        Triple("WORLD", "构思世界", TideAccent.MINT),
        Triple("CHARACTER", "塑造角色卡", TideAccent.MINT),
        Triple(WorkshopDraft.WORLDBOOK, "生成世界书", TideAccent.BLUE),
        Triple("MODULE", "设计模块", TideAccent.APRICOT),
    )
    Scaffold(topBar = { CompactToolbar(title = "工坊", tideHeading = true) {
        IconButton(onClick = onSettings) { Icon(AppIcons.Settings, "设置") }
    } }, containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 660.dp).fillMaxSize(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    FilledTonalButton(colors = tideTonalButtonColors(), onClick = onCreateManualWorld, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(AppIcons.Add, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("手动创建世界")
                    }
                }
                for (pair in entries.chunked(2)) item(key = pair.first().first) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for ((kind, title, accent) in pair) WorkshopTile(kind, title, accent,
                            Modifier.weight(1f).fillMaxHeight()) { onCreateKind(kind) }
                    }
                }
                item {
                    Card(onClick = { onLibrary(1) }, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(AppIcons.Library, null, Modifier.size(20.dp))
                            Text("整理已有资料", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Icon(AppIcons.Back, null, Modifier.size(18.dp).rotate(180f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun WorkshopTile(kind: String, title: String, accent: TideAccent, modifier: Modifier, onClick: () -> Unit) {
    val colors = tideAccent(accent)
    Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = colors.surface, contentColor = colors.text)) {
        Column(Modifier.fillMaxWidth().heightIn(min = 128.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small) {
                    Icon(when (kind) {
                        "WORLD" -> AppIcons.World
                        "CHARACTER" -> AppIcons.Relationship
                        WorkshopDraft.WORLDBOOK -> AppIcons.Library
                        else -> AppIcons.Workshop
                    }, null, Modifier.padding(12.dp).size(22.dp), tint = colors.text)
                }
                Icon(AppIcons.Back, null, Modifier.size(18.dp).rotate(135f))
            }
            Spacer(Modifier.weight(1f))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}
