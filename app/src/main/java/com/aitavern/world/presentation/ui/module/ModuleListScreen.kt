package com.aitavern.world.presentation.ui.module

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.CompactToolbar
import com.aitavern.world.presentation.ui.common.TagFilters
import com.aitavern.world.presentation.ui.common.ItemTags
import com.aitavern.world.presentation.ui.common.ShelfSearch
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.tideAccent
import com.aitavern.world.data.repository.AtlasKinds
import com.aitavern.world.presentation.viewmodel.ModuleViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleListScreen(
    moduleViewModel: ModuleViewModel = hiltViewModel(),
    onSettings: () -> Unit,
    onModuleClick: (String) -> Unit
) {
    val tagModel: com.aitavern.world.presentation.viewmodel.TagViewModel = hiltViewModel()
    val tagCatalog by tagModel.catalog.collectAsState()
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val modules by moduleViewModel.libraryModules.collectAsState()
    val loading by moduleViewModel.libraryLoading.collectAsState()
    val error by moduleViewModel.libraryError.collectAsState()
    val listed = remember(modules) { modules.filterNot { PlayableModule.isLegacyOnly(it.moduleType) } }
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(listed, query, selectedTag, tagCatalog) {
        val term = query.trim()
        listed.filter { tagCatalog.matches("MODULE", it.id, selectedTag) && (term.isEmpty() || it.name.contains(term, true) ||
            it.catalogDescription().contains(term, true) || it.tags.contains(term, true) ||
            (it.moduleType == "ATLAS_PLACES" && "地图".contains(term)) ||
            moduleTypeLabel(it.moduleType).contains(term, true)) }
    }
    Scaffold(topBar = { CompactToolbar(title = "模块库", tideHeading = true) {
        IconButton(onClick = onSettings) { Icon(AppIcons.Settings, "设置") }
    } },
        containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 840.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ShelfSearch(query, { query = it }, "搜索模块名称或用途")
                }
                item { TagFilters(com.aitavern.world.data.entity.TagScope.MODULE, selectedTag, { selectedTag = it }, tagModel) }
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { message -> item {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = moduleViewModel::loadLibrary) { Text("重新读取") }
                } }
                if (!loading && error == null && visible.isEmpty()) item {
                    Text(if (listed.isEmpty()) "本机还没有模块。" else "没有找到匹配的模块，试试其他关键词。",
                        Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(visible, key = { it.id }) { module ->
                    val accent = tideAccent(when (module.moduleType) {
                        "QUEST", "SHOP", "CRAFTING" -> TideAccent.APRICOT
                        "PEOPLE_PANEL", "RELATIONSHIP", "ATLAS_PEOPLE" -> TideAccent.LILAC
                        AtlasKinds.PLACES, "EXPLORATION", "JOURNEY" -> TideAccent.BLUE
                        else -> TideAccent.MINT
                    })
                    Card(onClick = { onModuleClick(module.id) }, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = accent.surface,
                            contentColor = accent.text)) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ModuleSymbol(module.moduleType, tideTile = true)
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(module.name, style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${moduleTypeLabel(module.moduleType)} · v${module.version}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = accent.text)
                                }
                                Icon(AppIcons.Back, null, Modifier.size(20.dp).rotate(180f),
                                    tint = accent.text)
                            }
                            Text(module.catalogDescription().ifBlank { "打开查看模块详情。" }, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                                color = accent.text)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Box(Modifier.weight(1f, fill = false)) { ItemTags("MODULE", module.id, tagModel) }
                                ModuleAvailability(PlayableModule.fromType(module.moduleType) != null)
                            }
                        }
                    }
                }
            }
        }
    }
}
