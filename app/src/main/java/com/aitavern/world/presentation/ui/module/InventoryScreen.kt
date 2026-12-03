package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.aitavern.world.presentation.viewmodel.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(worldId: String, branchId: String? = null, onOpenItem: (String, String?) -> Unit,
    onBack: () -> Unit, model: CommerceViewModel = hiltViewModel()) {
    val state by model.inventory.collectAsState()
    val held = state.items.filter { it.quantity > 0 }
    LaunchedEffect(worldId, branchId) { model.load(worldId, branchId) }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.MINT, title = { Text("背包") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") }
    }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Backpack, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text("随身物品", style = MaterialTheme.typography.titleLarge)
                        Text("${held.size} 类 · ${held.sumOf { it.quantity.toLong() }} 件", style = MaterialTheme.typography.bodySmall)
                        if (state.branchName.isNotBlank()) Text(state.branchName, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${formatBalance(state.balance)} 金币", style = MaterialTheme.typography.titleSmall)
                }
            } }
            state.readError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (held.isEmpty() && state.readError == null) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(AppIcons.Item, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
                    Text("背包还是空的", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                    Text("剧情中获得和在商店购买的物品会出现在这里。", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(held, key = { it.id }) { item ->
                OutlinedCard(onClick = { onOpenItem(item.id, state.branchId) }, modifier = Modifier.fillMaxWidth(),
                    border = tierCardBorder(item.name, item.quality)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Item, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            TierHighlightedText(item.name, tier = item.quality, style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (item.fromStory) "剧情获得" else "世界背包", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                if (item.quality.isNotBlank()) TierBadge(item.quality)
                            }
                            if (item.description.isNotBlank()) TierHighlightedText(item.description, maxLines = 2, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("×${item.quantity}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
