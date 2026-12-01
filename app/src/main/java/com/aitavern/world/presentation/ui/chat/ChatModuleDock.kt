package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.viewmodel.ModuleViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.module.PlayableModule

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun ChatModuleDock(worldId: String, onOpenShop: (String) -> Unit, onOpenInventory: (String) -> Unit,
                   onFeedback: suspend (String) -> Unit, onOpenGameplay: (String) -> Unit = {}, viewModel: ModuleViewModel = hiltViewModel()) {
    val library by viewModel.libraryModules.collectAsState()
    val installed by viewModel.installedModules.collectAsState()
    val installing by viewModel.installingModuleIds.collectAsState()
    val feedback by viewModel.actionFeedback.collectAsState()
    var picker by rememberSaveable(worldId) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun open(capability: PlayableModule) {
        focus.clearFocus(); keyboard?.hide(); picker = false
        when (capability) {
            PlayableModule.SHOP -> onOpenShop(worldId)
            PlayableModule.INVENTORY -> onOpenInventory(worldId)
            else -> onOpenGameplay(capability.type)
        }
    }
    val enabled = installed.filter { it.worldId == worldId && it.isEnabled }.mapNotNull {
        PlayableModule.fromInstance(it, library.find { module -> module.id == it.moduleId }?.moduleType)
    }.distinct()
    LaunchedEffect(worldId) { viewModel.loadWorldModules(worldId) }
    LaunchedEffect(feedback) { feedback?.let { viewModel.clearFeedback(); onFeedback(it) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(enabled) { capability ->
                AssistChip(onClick = { open(capability) }, label = { Text(capability.title) },
                    leadingIcon = { Icon(capability.icon, null, Modifier.size(18.dp)) })
            }
        }
        TextButton(onClick = { focus.clearFocus(); keyboard?.hide(); picker = true },
            contentPadding = PaddingValues(horizontal = 8.dp)) {
            Icon(AppIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("添加")
        }
    }
    if (picker) ModalBottomSheet(onDismissRequest = { picker = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("添加快捷入口", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp)) }
            items(library.filter { PlayableModule.fromType(it.moduleType) != null && !PlayableModule.isLegacyOnly(it.moduleType) }, key = { it.id }) { module ->
                val capability = PlayableModule.fromType(module.moduleType)!!
                val instance = installed.find { it.worldId == worldId && it.moduleId == module.id }
                val pending = "$worldId/${module.id}" in installing
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(capability.icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(capability.title, Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.titleMedium)
                        TextButton(enabled = !pending, modifier = Modifier.semantics {
                            contentDescription = (if (instance?.isEnabled == true) "打开" else "添加") + capability.title
                        }, onClick = {
                            when {
                                instance?.isEnabled == true -> open(capability)
                                instance != null -> viewModel.toggleModuleEnabled(instance.id, false)
                                else -> viewModel.installToWorld(worldId, module, generateShopItems = false)
                            }
                        }) { Text(if (pending) "添加中…" else if (instance?.isEnabled == true) "打开" else "添加") }
                    }
                }
            }
        }
    }
}

