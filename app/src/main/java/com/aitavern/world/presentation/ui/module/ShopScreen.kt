package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.tideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.engine.shop.ShopItem
import com.aitavern.world.domain.engine.shop.ShopState
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.*
import kotlinx.serialization.json.Json
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopScreen(worldId: String, moduleViewModel: ModuleViewModel = hiltViewModel(),
               model: CommerceViewModel = hiltViewModel(), onOpenInventory: () -> Unit, onNavigateBack: () -> Unit) {
    val installed by moduleViewModel.installedModules.collectAsState()
    val library by moduleViewModel.libraryModules.collectAsState()
    val feedback by moduleViewModel.actionFeedback.collectAsState()
    val purchasing by moduleViewModel.purchasing.collectAsState()
    val generating by moduleViewModel.shopGenerating.collectAsState()
    val wallet by model.inventory.collectAsState()
    val saving by model.saving.collectAsState()
    val saveError by model.error.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val instance = installed.firstOrNull { it.worldId == worldId && it.isEnabled &&
        PlayableModule.fromInstance(it, library.find { module -> module.id == it.moduleId }?.moduleType) == PlayableModule.SHOP }
    val parsed = remember(instance?.state) { runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<ShopState>(instance?.state ?: "{}") } }
    val shop = parsed.getOrDefault(ShopState())
    var selected by remember { mutableStateOf<ShopItem?>(null) }
    var quantity by remember { mutableIntStateOf(1) }
    var add by rememberSaveable { mutableStateOf(false) }
    var balance by rememberSaveable { mutableStateOf(false) }
    var confirmAi by remember { mutableStateOf(false) }
    LaunchedEffect(worldId) { moduleViewModel.loadWorldModules(worldId); model.load(worldId) }
    LaunchedEffect(feedback) { feedback?.let { moduleViewModel.clearFeedback(); snackbar.showSnackbar(it) } }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = {
        SubpageToolbar(accent = TideAccent.APRICOT, title = { Text("商店") }, navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(AppIcons.Back, "返回") } },
            actions = { IconButton(onClick = onOpenInventory) { Icon(AppIcons.Backpack, "打开背包") } })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                val accent = tideAccent(TideAccent.APRICOT)
                Surface(color = accent.surface,
                    contentColor = accent.text, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                    Text("可用余额", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatBalance(wallet.balance)} ${shop.currencyName}", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { model.error.value = null; balance = true }, enabled = !purchasing && !saving) { Text("设定余额") }
                    }
                }
            } }
            if (instance == null) item { Text("当前世界尚未启用商店，请回到聊天页添加。", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("商品", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmAi = true }, enabled = !generating && !purchasing && !saving) { Text(if (generating) "生成中…" else "AI 补货") }
                    TextButton(onClick = { model.error.value = null; add = true }, enabled = !generating && !purchasing && !saving) {
                        Icon(AppIcons.Add, null, Modifier.size(18.dp)); Text("添加商品")
                    }
                } }
                if (parsed.isFailure) item { Text("商品数据无法读取，请检查商店资料。", color = MaterialTheme.colorScheme.error) }
                wallet.readError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                if (shop.items.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AppIcons.Shop, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
                        Text("货架还是空的", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                        Text("添加符合这个世界的商品，就可以开始交易。", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { model.error.value = null; add = true }, Modifier.padding(top = 20.dp), enabled = !saving && !generating) { Text("添加第一件商品") }
                    }
                }
                items(shop.items, key = { it.id }) { item ->
                    val soldOut = item.stock == 0 || item.id in shop.soldOutItems
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(AppIcons.Item, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(item.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
                                Text(if (soldOut) "售罄" else if (item.stock < 0) "充足" else "余 ${item.stock} 件", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${item.price} ${shop.currencyName}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Button(onClick = { selected = item; quantity = 1 }, enabled = !soldOut && !purchasing && !generating && !saving && wallet.readError == null) { Text("购买") }
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { item ->
        val total = item.price.toLong() * quantity
        AlertDialog(onDismissRequest = { if (!purchasing) selected = null }, title = { Text(item.name) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.description)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("数量", Modifier.weight(1f))
                    OutlinedButton(onClick = { quantity-- }, enabled = quantity > 1 && !purchasing) { Text("−") }
                    Text(quantity.toString(), Modifier.padding(horizontal = 16.dp))
                    OutlinedButton(onClick = { quantity++ }, enabled = quantity < minOf(if (item.stock < 0) 999 else item.stock, 999) && !purchasing) { Text("＋") }
                }
                Text("合计 $total ${shop.currencyName}", style = MaterialTheme.typography.titleMedium)
                if (wallet.balance < total) Text("余额不足，当前只有 ${formatBalance(wallet.balance)} ${shop.currencyName}", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { Button(enabled = !purchasing && wallet.balance >= total && instance != null, onClick = {
            instance?.let { moduleViewModel.purchaseShopItem(worldId, it.id, item.id, quantity) }; selected = null
        }) { Text("确认购买") } }, dismissButton = { TextButton(onClick = { selected = null }, enabled = !purchasing) { Text("取消") } })
    }
    if (add && instance != null) AddShopItemDialog(saving, saveError, { if (!saving) add = false }) { item ->
        model.addItem(worldId, instance.id, item) { add = false }
    }
    if (balance) BalanceDialog(formatBalance(wallet.balance), saving, saveError, { if (!saving) balance = false }) { value ->
        model.setBalance(worldId, value) { balance = false }
    }
    if (confirmAi) AlertDialog(onDismissRequest = { confirmAi = false }, title = { Text("用 AI 重新生成商品？") },
        text = { Text("会使用当前模型连接，替换货架上的商品，可能产生模型费用。已买入背包的物品会保留。") },
        confirmButton = { TextButton(onClick = { confirmAi = false; instance?.let { moduleViewModel.regenerateShopItems(it.id, worldId) } }) { Text("生成商品") } },
        dismissButton = { TextButton(onClick = { confirmAi = false }) { Text("取消") } })
}

@Composable
private fun BalanceDialog(initial: String, saving: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("设定金币余额") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("手动调整当前世界的游戏资源，并记录这次修改。")
            OutlinedTextField(value, { value = it }, label = { Text("金币") }, singleLine = true, enabled = !saving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = { onSave(value) }, enabled = !saving) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") } })
}

@Composable
private fun AddShopItemDialog(saving: Boolean, error: String?, onDismiss: () -> Unit, onAdd: (ShopItem) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var stock by rememberSaveable { mutableStateOf("-1") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("添加商品") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 440.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            OutlinedTextField(name, { name = it }, label = { Text("商品名称") }, singleLine = true, enabled = !saving)
            OutlinedTextField(description, { description = it }, label = { Text("物品说明") }, minLines = 2, maxLines = 4, enabled = !saving)
            OutlinedTextField(price, { price = it }, label = { Text("单价（金币）") }, singleLine = true, enabled = !saving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(stock, { stock = it }, label = { Text("库存（-1 表示不限量）") }, singleLine = true, enabled = !saving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = { onAdd(ShopItem(UUID.randomUUID().toString(), name.trim(), description.trim(), price.toInt(), stock = stock.toInt())) },
        enabled = !saving && name.isNotBlank() && price.toIntOrNull()?.let { it >= 0 } == true && stock.toIntOrNull()?.let { it in -1..1_000_000 } == true) { Text("上架") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") } })
}


