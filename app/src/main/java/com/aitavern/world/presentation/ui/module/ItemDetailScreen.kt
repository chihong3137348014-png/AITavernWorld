package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.TierBadge
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import com.aitavern.world.presentation.ui.common.tierCardBorder
import com.aitavern.world.presentation.viewmodel.ItemDetailViewModel
import com.aitavern.world.util.TimeUtil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailScreen(onBack: () -> Unit, onInventory: (String?) -> Unit, onUse: (String, String?) -> Unit = { _, _ -> },
    onGuide: () -> Unit = {}, model: ItemDetailViewModel = hiltViewModel()) {
    val state by model.state.collectAsState()
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.MINT, title = { Text("物品详情") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") }
    }) }, bottomBar = {
        if (model.sourceMessageId.isNotBlank()) Surface(tonalElevation = 2.dp) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), contentAlignment = Alignment.Center) {
                OutlinedButton(onClick = { onInventory(state.branchId) }, enabled = state.item != null,
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(AppIcons.Backpack, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("打开背包")
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 840.dp).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                state.item?.let { item ->
                    item {
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer,
                            border = tierCardBorder(item.name, item.quality)) {
                            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Icon(AppIcons.Item, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                TierHighlightedText(item.name, tier = item.quality, style = MaterialTheme.typography.headlineMedium)
                                if (item.quantity > 0) Text("持有 ${item.quantity} 件", style = MaterialTheme.typography.titleMedium)
                                if (model.sourceMessageId.isNotBlank()) Text("这次获得 ${item.origins.filter { it.messageId == model.sourceMessageId }.sumOf { it.quantity }} 件",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) { Text("类别", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(item.category.ifBlank { "未注明" }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium) }
                            Column(Modifier.weight(1f)) { Text("品质", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Box(Modifier.padding(top = 6.dp)) {
                                    if (item.quality.isBlank()) Text("未注明", style = MaterialTheme.typography.titleMedium)
                                    else TierBadge(item.quality)
                                } }
                        }
                    }
                    item { Text("物品说明", style = MaterialTheme.typography.titleMedium)
                        SelectionContainer { TierHighlightedText(item.description.ifBlank { "剧情尚未提供这件物品的具体说明。" }, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge) } }
                    item {
                        if (item.id == "stored:mist_world_guide") OutlinedButton(onClick = onGuide, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("阅读世界指南") }
                        else if (item.quantity > 0) Button(onClick = { onUse(item.id, state.branchId) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("使用物品") }
                    }
                    item { Text("获得来源", style = MaterialTheme.typography.titleMedium)
                        if (item.origins.isEmpty()) Text("来自世界背包。旧记录没有保存具体的获得剧情。", Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(item.origins.asReversed().withIndex().toList(), key = { "${it.index}-${it.value.messageId}" }) { (_, origin) ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (origin.chapter > 0) "第 ${origin.chapter} 幕 · 获得 ${origin.quantity} 件" else "玩法行动 · 获得 ${origin.quantity} 件", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary)
                                Text(TimeUtil.formatRelative(origin.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                SelectionContainer { TierHighlightedText(origin.excerpt + if (origin.excerpt.length == 360) "…" else "", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }
            }
        }
    }
}
