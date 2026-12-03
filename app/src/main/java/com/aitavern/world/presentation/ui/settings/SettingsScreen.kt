package com.aitavern.world.presentation.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.AIProviderEntity
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.ShelfTabs
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.viewmodel.SettingsViewModel
import com.aitavern.world.presentation.viewmodel.ConnectionDraft
import com.aitavern.world.presentation.viewmodel.ProviderConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onDiagnostics: () -> Unit = {}
) {
    val providers by viewModel.providers.collectAsState()
    val backupStatus by viewModel.backupStatus.collectAsState()
    val backupBusy by viewModel.backupBusy.collectAsState()
    val conversationSettings by viewModel.conversationSettings.collectAsState()
    var selectedTab by rememberSaveable("settings-tabs-v2") { mutableIntStateOf(0) }
    var connectionInitial by remember { mutableStateOf<ConnectionDraft?>(null) }
    var editingProvider by remember { mutableStateOf<AIProviderEntity?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importConnection = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val draft = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream -> stream.bufferedReader().use { reader ->
                        val buffer = CharArray(65_537)
                        var size = 0
                        while (size < buffer.size) {
                            val count = reader.read(buffer, size, buffer.size - size)
                            if (count < 0) break
                            size += count
                        }
                        ConnectionDraft.importPrivate(String(buffer, 0, size))
                    } } ?: error("无法读取文件")
                }
                editingProvider = null
                connectionInitial = draft.copy(asMain = draft.asMain || providers.none { it.isMainAI }, asSub = draft.asSub || providers.none { it.isSubAI })
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { viewModel.reportStatus("未导入：请选择有效的星梦私人连接 JSON 文件（不超过 64 KB）") }
        }
    }
    var showDisplayRules by remember { mutableStateOf(false) }
    var showTierRules by rememberSaveable { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    val loadBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importBackup(it) }
    }
    BackupExportDialog(showBackup, { showBackup = false }, viewModel)

    val snackbarHostState = remember { SnackbarHostState() }


    LaunchedEffect(backupStatus) {
        backupStatus?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBackupStatus()
        }
    }

    val tabAccent = when (selectedTab) {
        1 -> TideAccent.MINT
        2 -> TideAccent.APRICOT
        else -> TideAccent.BLUE
    }
    Scaffold(
        topBar = {
            SubpageToolbar(title = { Text("设置") },
                accent = tabAccent, navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(AppIcons.Back, "返回")
                    }
                }, actions = {
                TextButton(onClick = onDiagnostics) { Text("错误日志") }
            })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            ShelfTabs(listOf("连接", "人设", "数据"), selectedTab, tabAccent) { selectedTab = it }
            if (backupBusy) LinearProgressIndicator(Modifier.fillMaxWidth())

            when (selectedTab) {
                0 -> AIProvidersTab(
                    providers = providers,
                    onAddProvider = {
                        editingProvider = null
                        connectionInitial = ConnectionDraft(asMain = providers.none { it.isMainAI }, asSub = true)
                    },
                    onImport = { importConnection.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onEdit = { editingProvider = it; connectionInitial = ConnectionDraft.from(it) },
                    onUseForBoth = viewModel::useForBoth,
                    onSetMain = { viewModel.setMainAI(it) },
                    onSetSub = { viewModel.setSubAI(it) },
                    onDelete = { viewModel.deleteProvider(it) }
                )
                1 -> Box(Modifier.fillMaxSize().padding(16.dp)) {
                    ConversationSettingsEditor(conversationSettings, viewModel::saveConversationSettings)
                }
                2 -> DataManagementTab(
                    onDisplayRules = { showDisplayRules = true },
                    onTierRules = { showTierRules = true },
                    onExport = { if (!backupBusy) showBackup = true },
                    onImport = { if (!backupBusy) loadBackup.launch(arrayOf("application/zip", "application/json", "application/octet-stream")) }
                )
            }
        }
    }

    if (showDisplayRules) ReplyDisplaySettingsScreen(onBack = { showDisplayRules = false })
    if (showTierRules) TierHighlightSettingsScreen(onBack = { showTierRules = false })

    connectionInitial?.let { initial ->
        val editorScope = rememberCoroutineScope()
        val connection = remember(initial, editingProvider?.id) { ProviderConnection(initial, editorScope) }
        ProviderConnectionScreen(connection, editingProvider, viewModel::saveConnection, onDismiss = { connectionInitial = null; editingProvider = null })
    }


}

@Composable
private fun AIProvidersTab(
    providers: List<AIProviderEntity>,
    onAddProvider: () -> Unit,
    onImport: () -> Unit,
    onEdit: (AIProviderEntity) -> Unit,
    onUseForBoth: (AIProviderEntity) -> Unit,
    onSetMain: (String) -> Unit,
    onSetSub: (String) -> Unit,
    onDelete: (AIProviderEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(onClick = onAddProvider, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("添加模型连接")
            }
            TextButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("导入私人连接") }
        }
        if (providers.isEmpty()) item {
            Text("还没有模型连接", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(providers.size) { index ->
            val provider = providers[index]
            ProviderCard(
                provider = provider,
                onSetMain = { onSetMain(provider.id) },
                onSetSub = { onSetSub(provider.id) },
                onEdit = { onEdit(provider) },
                onUseForBoth = { onUseForBoth(provider) },
                onDelete = { onDelete(provider) }
            )
        }
        item { SpeechConnectionEntry() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderCard(
    provider: AIProviderEntity,
    onSetMain: () -> Unit,
    onSetSub: () -> Unit,
    onEdit: () -> Unit,
    onUseForBoth: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (provider.providerType) {
                        "OPENAI", "OPENAI_COMPATIBLE" -> Icons.Default.AutoAwesome
                        "ANTHROPIC" -> Icons.Default.Psychology
                        "GEMINI" -> Icons.Default.Star
                        else -> Icons.Default.Cloud
                    },
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(provider.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        provider.defaultModel ?: "未设置模型",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        provider.apiBaseUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, "编辑连接 ${provider.name}")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "删除", tint = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (!(provider.isMainAI && provider.isSubAI)) TextButton(onClick = onUseForBoth) { Text("主副 AI 共用此连接") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = provider.isMainAI,
                    onClick = onSetMain,
                    label = { Text(if (provider.isMainAI) "✓ 主 AI" else "设为主 AI") },
                    leadingIcon = if (provider.isMainAI) {
                        { Icon(Icons.Default.Star, null, modifier = Modifier.size(16.dp)) }
                    } else null
                )
                FilterChip(
                    selected = provider.isSubAI,
                    onClick = onSetSub,
                    label = { Text(if (provider.isSubAI) "✓ 副 AI" else "设为副 AI") },
                    leadingIcon = if (provider.isSubAI) {
                        { Icon(Icons.Default.Build, null, modifier = Modifier.size(16.dp)) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun DataManagementTab(
    onExport: () -> Unit,
    onImport: () -> Unit,
    onDisplayRules: () -> Unit,
    onTierRules: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SettingsItem(icon = Icons.Default.VisibilityOff, title = "正文隐藏规则", subtitle = "手动添加并预览要隐藏的段落", onClick = onDisplayRules) }
        item { SettingsItem(icon = Icons.Default.Palette, title = "品阶高亮", subtitle = "设置关键词、文字颜色和流光", onClick = onTierRules) }
        item {
            SettingsItem(
                icon = Icons.Default.Upload,
                title = "导出数据",
                subtitle = "导出世界、聊天和资料，可选择包含图库图片",
                onClick = onExport
            )
        }
        item {
            SettingsItem(
                icon = Icons.Default.Download,
                title = "导入数据",
                subtitle = "从星梦 ZIP 或旧版 JSON 备份恢复，保留当前世界",
                onClick = onImport
            )
        }
        item {
            SettingsItem(
                icon = Icons.Default.Storage,
                title = "星梦本地存储安全",
                subtitle = "资料保存在本机；生成回复时，会发送当前上下文到你配置的 AI 服务",
                onClick = {}
            )
        }
        item {
            Text("星梦 ${com.aitavern.world.BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
        }
    }
}
