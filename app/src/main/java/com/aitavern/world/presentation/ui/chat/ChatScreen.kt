package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.domain.engine.module.SpecialFormats
import com.aitavern.world.domain.engine.worldbook.WorldbookTemplates
import com.aitavern.world.domain.engine.worldbook.WorldbookTemplateResult
import com.aitavern.world.domain.model.GenerationStatus
import com.aitavern.world.domain.model.MessageRole
import com.aitavern.world.domain.model.StRegexScript
import com.aitavern.world.domain.model.StoryItemGain
import com.aitavern.world.domain.model.itemsGainedIn
import com.aitavern.world.domain.engine.worldstate.ItemTextLink
import com.aitavern.world.presentation.ui.common.*
import com.aitavern.world.presentation.viewmodel.ChatViewModel
import com.aitavern.world.presentation.viewmodel.WorldbookTemplateViewModel
import com.aitavern.world.util.TimeUtil
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(worldId: String, branchId: String, viewModel: ChatViewModel, onNavigateBack: () -> Unit,
    onOpenShop: (String) -> Unit, onOpenInventory: (String) -> Unit, onOpenWorldbook: (String) -> Unit,
    onOpenGameplay: (String) -> Unit = {},
    suggestedInput: String = "", onSuggestedInputHandled: () -> Unit = {},
    usedItemMessageId: String = "", onUsedItemHandled: () -> Unit = {},
    onStoryChanged: (String) -> Unit = {},
    onOpenItem: (String, String) -> Unit,
    onOpenDuoPreset: () -> Unit = {}, onOpenConnections: () -> Unit = {},
    openFormats: Boolean = false, onFormatsOpened: () -> Unit = {}, onOpenGalleryIndex: () -> Unit = {},
    overviewOpening: Int? = null, onOverviewOpeningHandled: () -> Unit = {}, onManagePrompts: (() -> Unit)? = null) {
    val galleryModel: com.aitavern.world.presentation.viewmodel.GalleryViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val galleryItems by remember(branchId) { galleryModel.chat.saved(branchId) }.collectAsState(initial = emptyMap())
    val galleryPreview by remember(branchId, worldId) { galleryModel.chat.preview(branchId, worldId) }.collectAsState(initial = emptyList())
    val galleryStatus by galleryModel.status.collectAsState()
    val libraryImages by galleryModel.images.collectAsState()
    val galleryWeb = remember(worldId, libraryImages) { GalleryWebAssets(worldId, libraryImages, galleryModel.gallery.storage) }
    val messages by viewModel.messages.collectAsState()
    val templateModel: WorldbookTemplateViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val statusEntries by remember(worldId) { templateModel.statusEntries(worldId) }.collectAsState(emptyList())
    val appearance: com.aitavern.world.presentation.viewmodel.WorldViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val covers by appearance.worldCovers.collectAsState()
    val opacities by appearance.worldBackgroundOpacities.collectAsState()
    val coverPath = covers[worldId]
    val backgroundOpacity = opacities[worldId] ?: DEFAULT_WORLD_BACKGROUND_OPACITY
    var showBackground by rememberSaveable(worldId) { mutableStateOf(false) }
    val latestPlayableId = remember(messages) { messages.lastOrNull { it.role == "ASSISTANT" || it.role == "USER" }?.id }
    val displayRules by viewModel.displayRules.collectAsState()
    val duoControls by viewModel.duoControls.collectAsState()
    val duoSaving by viewModel.duoSaving.collectAsState()
    val duoRules = duoControls?.displayRules.orEmpty()
    var showDuoControls by remember { mutableStateOf(false) }
    val modules: com.aitavern.world.presentation.viewmodel.ModuleViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val installed by modules.installedModules.collectAsState()
    val formatsEnabled = installed.any { it.worldId == worldId && it.isEnabled && it.moduleId == SpecialFormats.ID }
    var showFormats by rememberSaveable(worldId, branchId) { mutableStateOf(false) }
    var formatDraft by rememberSaveable(worldId, branchId) { mutableStateOf<String?>(null) }
    LaunchedEffect(openFormats, formatsEnabled) {
        if (openFormats && formatsEnabled) {
            showFormats = true
            onFormatsOpened()
        }
    }
    val generationStatus by viewModel.generationStatus.collectAsState()
    val resetting by viewModel.resettingStory.collectAsState()
    val streamingContent by viewModel.streamingContent.collectAsState()
    val currentBranch by viewModel.currentBranch.collectAsState()
    val worldName by viewModel.worldName.collectAsState()
    val cardOpenings by viewModel.cardOpenings.collectAsState()
    val openingBusy by viewModel.openingBusy.collectAsState()
    var showCardOpenings by rememberSaveable(worldId, branchId) { mutableStateOf(false) }
    var openDedicatedPage by rememberSaveable(worldId, branchId) { mutableStateOf(false) }
    val loading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val lastPromptBudget by viewModel.lastPromptBudget.collectAsState()
    val promptBudgetError by viewModel.promptBudgetError.collectAsState()
    var showPromptBudget by rememberSaveable(worldId, branchId) { mutableStateOf(false) }
    val storySnapshot by viewModel.storySnapshot.collectAsState()
    val inventory by viewModel.inventory.collectAsState()
    val questNotices = remember(inventory.gameplay.quests) { inventory.gameplay.quests.notices.groupBy { it.messageId } }
    val itemLinks = remember(inventory.items) { inventory.items.map { ItemTextLink(it.id, it.name) } }
    val conversationSettings by viewModel.conversationSettings.collectAsState()
    val dialogueSpeakers = remember(storySnapshot.people, conversationSettings.userName) {
        storySnapshot.people.values.mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }.toSet() +
            conversationSettings.userName.trim()
    }
    val runtimeBranchId = currentBranch?.id ?: branchId
    val relationScenes = remember(worldId, runtimeBranchId, storySnapshot.relations) { storySnapshot.relations.byScene() }
    val cardRuntimeSession = remember(worldId, runtimeBranchId) { CardRuntimeSession() }
    val cardRuntimeModel: CardScriptViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val hasCardScripts by produceState(false, worldId) {
        value = cardRuntimeModel.repository.hasScripts(worldId)
    }
    val displayViewModel: com.aitavern.world.presentation.viewmodel.ReplyDisplayViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val displaySettings by displayViewModel.settings.collectAsState()
    var showDisplayRules by remember { mutableStateOf(false) }
    val hasIdentityOverride by viewModel.hasIdentityOverride.collectAsState()
    val busy = generationStatus == GenerationStatus.STREAMING
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); viewModel.error.value = null } }
    LaunchedEffect(galleryStatus) { galleryStatus?.let { snackbar.showSnackbar(it); galleryModel.status.value = null } }
    var inputText by rememberSaveable(worldId, currentBranch?.id) { mutableStateOf("") }
    val formatAction: ((String) -> Unit)? = if (formatsEnabled && !loading && !resetting) { command ->
        showFormats = false
        if (inputText.isBlank() || inputText == command) inputText = command else formatDraft = command
    } else null
    LaunchedEffect(suggestedInput, currentBranch?.id) {
        if (suggestedInput.isNotBlank() && currentBranch != null) {
            if (inputText.isBlank()) inputText = suggestedInput
            else snackbar.showSnackbar("旅程已保存，保留了你当前输入的草稿")
            onSuggestedInputHandled()
        }
    }
    var showIdentity by remember { mutableStateOf(false) }
    var showStoryMemory by remember { mutableStateOf(false) }
    var showReading by remember { mutableStateOf(false) }
    var toolbarMenu by remember { mutableStateOf(false) }
    var rewindToStart by remember { mutableStateOf<Boolean?>(null) }
    var fontSize by rememberSaveable { mutableIntStateOf(18) }
    var relaxedLines by rememberSaveable { mutableStateOf(true) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var showBranchDialog by remember { mutableStateOf<MessageEntity?>(null) }
    var messageToDelete by remember { mutableStateOf<MessageEntity?>(null) }
    var speechMessage by remember(worldId, branchId) { mutableStateOf<MessageEntity?>(null) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var previousCount by remember(currentBranch?.id) { mutableIntStateOf(0) }
    val usesDisplayRules = displayRules.isNotEmpty() || duoRules.isNotEmpty()
    val displayDepths = remember(messages, usesDisplayRules) {
        if (!usesDisplayRules) emptyMap() else messages.asReversed()
            .filter { it.role == "USER" || it.role == "ASSISTANT" }
            .mapIndexed { depth, message -> message.id to depth }.toMap()
    }
    val canJump by remember { derivedStateOf { listState.canScrollForward } }
    LaunchedEffect(worldId, branchId) {
        viewModel.loadChat(worldId, branchId, overviewOpening) { dedicated ->
            onOverviewOpeningHandled()
            if (dedicated) {
                openDedicatedPage = true
                showCardOpenings = true
            }
        }
    }
    LaunchedEffect(usedItemMessageId, messages, loading, busy) {
        if (usedItemMessageId.isNotBlank() && !loading && !busy && messages.any { it.id == usedItemMessageId }) {
            if (viewModel.replyToUsedItem(usedItemMessageId)) onUsedItemHandled()
        }
    }
    LaunchedEffect(messages.size, currentBranch?.id) {
        val firstLoad = previousCount == 0
        val newUserTurn = messages.size > previousCount && messages.lastOrNull()?.role == "USER"
        previousCount = messages.size
        if (messages.isNotEmpty() && (firstLoad || newUserTurn)) listState.scrollToItem(messages.lastIndex)
    }

    var originalPanel by remember(worldId, branchId) { mutableStateOf<SpecialFormats.Panel?>(null) }
    var phoneSentAfter by remember(worldId, branchId) { mutableStateOf<String?>(null) }
    var phoneFailure by remember(worldId, branchId) { mutableStateOf<String?>(null) }
    LaunchedEffect(messages, busy, formatsEnabled) {
        if (!formatsEnabled) originalPanel = null
        val marker = phoneSentAfter
        if (marker != null && !busy) {
            val index = messages.indexOfFirst { it.id == marker }
            val replies = messages.drop(index + 1).filter { it.role == "ASSISTANT" && !it.isDeleted }
            for (reply in replies) {
                val opening = Regex(SpecialFormats.openingPattern).find(reply.content) ?: continue
                val kind = SpecialFormats.kind(opening.value) ?: continue
                val end = reply.content.indexOf("[/${kind.name}]", opening.range.last + 1)
                if (end >= 0) SpecialFormats.read(kind, opening.value,
                    reply.content.substring(opening.range.last + 1, end))?.let { originalPanel = it }
            }
            if (replies.isNotEmpty()) phoneSentAfter = null
        }
    }
    LaunchedEffect(error) { if (originalPanel != null && error != null) phoneFailure = error }
    originalPanel?.let { panel ->
        OriginalPhone(panel, "$worldId/$branchId", busy, phoneFailure, onSend = { command ->
            if (busy || loading || resetting || !formatsEnabled) false else {
                phoneFailure = null
                phoneSentAfter = messages.lastOrNull()?.id ?: ""
                viewModel.sendMessage(command)
                true
            }
        }, onClose = { originalPanel = null }, gallery = galleryWeb)
    }
    CompositionLocalProvider(LocalOriginalPhone provides { panel -> originalPanel = panel; phoneFailure = null },
        LocalCardRuntimeSession provides cardRuntimeSession, LocalDialogueSpeakers provides dialogueSpeakers,
        LocalGalleryWebAssets provides galleryWeb) {
    Box(Modifier.fillMaxSize()) {
    WorldCoverBackdrop(coverPath, backgroundOpacity, Modifier.matchParentSize())
    Scaffold(modifier = Modifier.imePadding(), containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) },
        topBar = { CompactToolbar(title = worldName,
            navigation = { IconButton(onClick = onNavigateBack) { Icon(AppIcons.Back, "返回世界") } }) {
                IconButton(onClick = { showStoryMemory = true }) { Icon(Icons.Outlined.MenuBook, "查看剧情记忆") }
                Box {
                    IconButton(onClick = { toolbarMenu = true }) { Icon(Icons.Default.MoreHoriz, "聊天菜单") }
                    DropdownMenu(toolbarMenu, { toolbarMenu = false }) {
                        if (duoControls != null) DropdownMenuItem(text = { Text("双人成行控制台") },
                            onClick = { toolbarMenu = false; showDuoControls = true },
                            leadingIcon = { Icon(Icons.Outlined.Tune, null) })
                        DropdownMenuItem(text = { Text("查看世界书") }, onClick = { toolbarMenu = false; onOpenWorldbook(worldId) }, leadingIcon = { Icon(com.aitavern.world.presentation.ui.common.AppIcons.Library, null) })
                        DropdownMenuItem(text = { Text("本世界图鉴") }, onClick = { toolbarMenu = false; onOpenGalleryIndex() })
                        if (coverPath != null) DropdownMenuItem(text = { Text("封面背景") },
                            onClick = { toolbarMenu = false; showBackground = true }, leadingIcon = { Icon(Icons.Outlined.Image, null) })
                        DropdownMenuItem(text = { Text("阅读设置") }, onClick = { toolbarMenu = false; showReading = true }, leadingIcon = { Icon(Icons.Outlined.TextFields, null) })
                        DropdownMenuItem(text = { Text("人设与作者注释") }, onClick = { toolbarMenu = false; showIdentity = true }, leadingIcon = { Icon(Icons.Outlined.Person, null) })
                        if (lastPromptBudget != null) DropdownMenuItem(text = { Text("提示词预算") },
                            onClick = { toolbarMenu = false; showPromptBudget = true })
                        if (onManagePrompts != null) DropdownMenuItem(text = { Text("提示词管理") },
                            onClick = { toolbarMenu = false; onManagePrompts() })
                        Divider()
                        DropdownMenuItem(text = { Text("回溯上一轮") }, enabled = messages.isNotEmpty() && !loading && !resetting,
                            onClick = { toolbarMenu = false; rewindToStart = false }, leadingIcon = { Icon(Icons.Outlined.Undo, null) })
                        DropdownMenuItem(text = { Text("重置剧情") }, enabled = messages.isNotEmpty() && !loading && !resetting,
                            onClick = { toolbarMenu = false; rewindToStart = true }, leadingIcon = { Icon(Icons.Outlined.RestartAlt, null) })
                    }
                }
            } },
        bottomBar = { Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Divider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (hasCardScripts && currentBranch != null && !loading) key(worldId, runtimeBranchId, conversationSettings.userName) {
                        InlineCardScript("", emptyList(),
                            com.aitavern.world.data.repository.CardScriptTarget(worldId, runtimeBranchId, "", conversationSettings.userName),
                            onDraft = ({ action: String ->
                                if (inputText.isBlank() || inputText == action) inputText = action else formatDraft = action
                            }).takeUnless { resetting },
                            onSend = ({ action: String -> viewModel.sendMessage(action) }).takeUnless { busy || resetting },
                            model = cardRuntimeModel, standalone = true)
                    }
                    ChatModuleDock(worldId = worldId, onOpenShop = onOpenShop, onOpenInventory = onOpenInventory,
                        onOpenGameplay = { type ->
                            if (type == SpecialFormats.TYPE) showFormats = true else onOpenGameplay(type)
                        }, onFeedback = { snackbar.showSnackbar(it) }, viewModel = modules)
                    if (messages.isNotEmpty() || busy || generationStatus == GenerationStatus.FAILED)
                        ChatResponseActions(generationStatus, messages.lastOrNull()?.role, viewModel::retryLastInput, viewModel::continueGeneration)
                    Row(verticalAlignment = Alignment.Bottom) {
                        OutlinedTextField(inputText, { inputText = it }, Modifier.weight(1f), enabled = !resetting,
                            placeholder = { Text("写下行动…") }, maxLines = 5,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant))
                        Spacer(Modifier.width(10.dp))
                        if (busy) FilledIconButton(onClick = { viewModel.stopGeneration() }, Modifier.size(50.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                            Icon(Icons.Default.Stop, "停止生成")
                        } else FilledIconButton(onClick = { val text = inputText; inputText = ""; viewModel.sendMessage(text) },
                            modifier = Modifier.size(50.dp), enabled = inputText.isNotBlank() && !loading && !resetting) { Icon(Icons.Default.ArrowUpward, "发送行动") }
                    }
                }
            }
        } }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(state = listState, modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 72.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else if (messages.isEmpty() && !busy) item {
                    val opening: @Composable () -> Unit = {
                        if (cardOpenings.isNotEmpty()) {
                            Button(onClick = { showCardOpenings = true }, enabled = !openingBusy) { Text("选择角色卡开场") }
                        } else {
                            Button(onClick = { viewModel.sendMessage("请依据这个世界的背景与规则展开故事开场，以连贯的长篇叙事呈现环境、事件和自然出现的人物，停在我可以参与的节点。") }) { Text("展开故事开场") }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        opening()
                    }
                }
                itemsIndexed(messages, key = { _, message -> message.id }) { _, message ->
                    val gains = remember(message.id, storySnapshot.items) { storySnapshot.itemsGainedIn(message.id) }
                    ChatMessageItem(message, fontSize, relaxedLines, !busy, gains, itemLinks, displaySettings,
                        displayRules, displayDepths[message.id],
                        onItem = { id -> onOpenItem(id, if (gains.any { "story:${it.key}" == id }) message.id else "") },
                        onBranch = { showBranchDialog = message },
                        onRegenerate = if (message.role == "ASSISTANT" && messages.lastOrNull()?.id == message.id &&
                            com.aitavern.world.domain.engine.worldstate.StoryProjector.metadata(message)["cardOpening"] == null)
                            ({ viewModel.regenerate(message.id) }) else null,
                        onEdit = { editingMessage = message }, onDelete = { messageToDelete = message },
                        onSpeak = if (message.role == "ASSISTANT") ({ speechMessage = message }) else null,
                        duoRules = duoRules, onChoice = if (!busy && !resetting && !loading &&
                            message.role == "ASSISTANT" && latestPlayableId == message.id) ({ choice ->
                            viewModel.sendMessage(choice)
                        }) else null, specialFormats = formatsEnabled, onFormatAction = formatAction,
                        hasBackdrop = coverPath != null && backgroundOpacity > 0,
                        gallery = GalleryReplyContext(galleryModel, galleryItems[message.id].orEmpty()),
                        cardUserName = conversationSettings.userName,
                        onCardDraft = ({ action: String ->
                            if (inputText.isBlank() || inputText == action) inputText = action else formatDraft = action
                        }).takeIf { !busy && !resetting && !loading && latestPlayableId == message.id })
                    if (!isWorkshop && message.role == "ASSISTANT" && message.worldId == worldId &&
                        message.branchId == runtimeBranchId && !message.isDeleted) {
                        relationScenes[message.id]?.let { groups ->
                            RelationshipScene(groups, Modifier.padding(top = 8.dp))
                        }
                    }
                    if (message.role == "ASSISTANT" && message.worldId == worldId && message.branchId == branchId && statusEntries.isNotEmpty()) {
                        val variables = remember(message.metadata) { WorldbookTemplates.variables(message) }
                        if (variables != null) {
                            for (entry in statusEntries.filter { it.worldId == worldId }) key(entry.id) {
                                var result by remember(entry, variables) { mutableStateOf<WorldbookTemplateResult?>(null) }
                                LaunchedEffect(entry, variables) { result = templateModel.templates.render(entry, variables) }
                                result?.let { rendered ->
                                    val text = rendered.text?.let(WorldbookTemplates::statusText) ?: rendered.error.orEmpty()
                                    if (text.isNotBlank()) OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(entry.name, style = MaterialTheme.typography.titleSmall)
                                            Text(text, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    for (notice in questNotices[message.id].orEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        com.aitavern.world.presentation.ui.module.QuestNoticeCard(notice,
                            if (notice.quest.key in inventory.gameplay.quests.active) ({ onOpenGameplay("QUEST") }) else null)
                    }
                }
                if (busy) item {
                    StreamingMessageBubble(streamingContent, fontSize, relaxedLines, displaySettings, displayRules, duoRules, formatsEnabled,
                        GalleryReplyContext(galleryModel, galleryPreview), worldId)
                }
                // A message may be taller than the viewport; its start is not the end of the story.
                item(key = "chat-end-anchor") { Spacer(Modifier.height(1.dp)) }
            }
            if (canJump) FilledTonalButton(onClick = { coroutineScope.launch {
                listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            } }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                Icon(Icons.Default.ArrowDownward, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("回到最新")
            }
        }
    }

    }
    }
    if (showBackground && coverPath != null) WorldBackgroundDialog(coverPath, backgroundOpacity,
        { showBackground = false }, { appearance.setWorldBackgroundOpacity(worldId, it) })
    (promptBudgetError ?: lastPromptBudget?.takeIf { showPromptBudget })?.let { report ->
        val closeBudget = {
            showPromptBudget = false
            viewModel.promptBudgetError.value = null
        }
        PromptBudgetDialog(report, onManagePrompts = onManagePrompts?.let { open ->
            { closeBudget(); open() }
        }, onDismiss = closeBudget)
    }
    if (showCardOpenings && !loading && cardOpenings.isNotEmpty() && messages.isEmpty()) {
        CardOpeningPicker(worldName, conversationSettings.userName, cardOpenings, displayRules, displaySettings,
            openingBusy, { index -> viewModel.chooseCardOpening(index) { showCardOpenings = false; openDedicatedPage = false } },
            { showCardOpenings = false; openDedicatedPage = false }, openDedicatedPage)
    }
    if (showFormats && formatsEnabled) SpecialFormatLauncher(if (busy || loading || resetting) null else { command ->
        val requested = SpecialFormats.Kind.values().firstOrNull { it.command == command }
        var existing: SpecialFormats.Panel? = null
        if (requested != null) for (message in messages.asReversed()) {
            if (message.role != "ASSISTANT" || message.isDeleted) continue
            val opening = "[${requested.name}]"
            val start = message.content.indexOf(opening)
            val end = message.content.indexOf("[/${requested.name}]", (start + opening.length).coerceAtLeast(0))
            if (start >= 0 && end > start) {
                existing = SpecialFormats.read(requested, opening, message.content.substring(start + opening.length, end))
                if (existing != null) break
            }
        }
        showFormats = false
        phoneFailure = null
        if (existing != null) originalPanel = existing else {
            phoneSentAfter = messages.lastOrNull()?.id ?: ""
            viewModel.sendMessage(command)
        }
    }, onClose = { showFormats = false })
    formatDraft?.let { command ->
        AlertDialog(onDismissRequest = { formatDraft = null }, title = { Text("替换当前草稿？") },
            text = { Text(command) },
            confirmButton = { TextButton(onClick = { inputText = command; formatDraft = null }) { Text("替换并填入") } },
            dismissButton = { TextButton(onClick = { formatDraft = null }) { Text("保留草稿") } })
    }

    rewindToStart?.let { toStart -> AlertDialog(onDismissRequest = { rewindToStart = null },
        title = { Text(if (toStart) "重新开始这个故事？" else "回到上一轮行动之前？") },
        text = { Text((if (toStart) "从空白剧情重新开场。" else "撤回最近一次行动及其后续内容，可以反复回溯。") +
            "剧情人物、记忆和剧情获得的物品会跟随回溯。原剧情保留在分支中；世界设定、共用货币与商城物品保留。") },
        confirmButton = { TextButton(onClick = {
            rewindToStart = null
            viewModel.rewindStory(toStart) { id ->
                inputText = ""
                onStoryChanged(id)
            }
        }) { Text(if (toStart) "重置剧情" else "回溯上一轮") } },
        dismissButton = { TextButton(onClick = { rewindToStart = null }) { Text("继续当前剧情") } }) }
    if (showReading) ModalBottomSheet(onDismissRequest = { showReading = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("自动为剧情配图", Modifier.weight(1f))
                Switch(conversationSettings.galleryEnabled, { viewModel.saveConversationSettings(conversationSettings.copy(galleryEnabled = it)) })
            }
            if (conversationSettings.galleryEnabled) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("允许 AI 主动调用插图", Modifier.weight(1f))
                Switch(conversationSettings.galleryAiCallsEnabled,
                    { viewModel.saveConversationSettings(conversationSettings.copy(galleryAiCallsEnabled = it)) },
                    Modifier.semantics { contentDescription = "允许 AI 主动调用插图" })
            }
            if (conversationSettings.galleryEnabled) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每条回复最多 ${conversationSettings.galleryLimit} 张", Modifier.weight(1f))
                TextButton({ viewModel.saveConversationSettings(conversationSettings.copy(galleryLimit = conversationSettings.galleryLimit - 1)) },
                    enabled = conversationSettings.galleryLimit > 1) { Text("减少") }
                TextButton({ viewModel.saveConversationSettings(conversationSettings.copy(galleryLimit = conversationSettings.galleryLimit + 1)) },
                    enabled = conversationSettings.galleryLimit < 6) { Text("增加") }
            }
            Text("文字大小", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(16, 18, 20).forEach { size -> FilterChip(fontSize == size, { fontSize = size }, label = { Text(when (size) {16 -> "标准"; 18 -> "舒适"; else -> "大字"}) }) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("宽松行距", Modifier.weight(1f)); Switch(relaxedLines, { relaxedLines = it })
            }
            OutlinedButton(onClick = { showReading = false; showDisplayRules = true }, modifier = Modifier.fillMaxWidth()) { Text("正文隐藏规则") }
            Surface(color = MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.medium) {
                StoryItemText("风沿着长街吹来。旅人轻声说：“我们到了。”", fontSize, relaxedLines,
                    emptyList(), Modifier.padding(18.dp)) {}
            }
            Button(onClick = { showReading = false }, modifier = Modifier.fillMaxWidth()) { Text("继续阅读") }
        }
    }
    speechMessage?.let { message -> DialogueSpeechPanel(worldId, branchId, message.id, message.content, storySnapshot, displaySettings) { speechMessage = null } }
    val controls = duoControls
    if (showDuoControls && controls != null) DuoControlDialog(controls, enabled = !busy && !duoSaving,
        onMode = { viewModel.changeDuoMode(it) }, onPanel = { panel, active -> viewModel.changeDuoPanel(panel, active) },
        onPreset = { showDuoControls = false; onOpenDuoPreset() },
        onConnections = { showDuoControls = false; onOpenConnections() },
        onClose = { showDuoControls = false })
    LaunchedEffect(duoControls != null) { if (duoControls == null) showDuoControls = false }
    if (showDisplayRules) com.aitavern.world.presentation.ui.settings.ReplyDisplaySettingsScreen(onBack = { showDisplayRules = false }, viewModel = displayViewModel)
    messageToDelete?.let { message -> AlertDialog(onDismissRequest = { messageToDelete = null }, title = { Text("删除这段内容？") },
        text = { Text("删除后，它的剧情变化将不再用于当前分支的记忆。") },
        confirmButton = { TextButton(onClick = { viewModel.deleteMessage(message.id); messageToDelete = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { messageToDelete = null }) { Text("保留") } }) }

    if (showStoryMemory) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showStoryMemory = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface { Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("当前分支的剧情记忆", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showStoryMemory = false }) { Text("关闭") }
                }
                com.aitavern.world.presentation.ui.world.StoryMemoryView(storySnapshot, Modifier.weight(1f))
            } }
        }
    }
    if (showIdentity) {
        AlertDialog(onDismissRequest = { showIdentity = false }, title = { Text("当前聊天人设与注释") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (hasIdentityOverride) "已单独设置，只影响当前聊天分支。" else "当前跟随全局人设；保存后会单独设置此分支。")
                if (hasIdentityOverride) TextButton(onClick = { viewModel.resetConversationSettings() }) { Text("恢复全局设置") }
                com.aitavern.world.presentation.ui.settings.ConversationSettingsEditor(conversationSettings) {
                    viewModel.saveConversationSettings(it)
                }
            } }, confirmButton = { TextButton(onClick = { showIdentity = false }) { Text("关闭") } })
    }

    // 分支创建对话框
    showBranchDialog?.let { targetMsg ->
        var branchName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBranchDialog = null },
            title = { Text("从这里展开另一条故事") },
            text = {
                Column {
                    Text("新分支保留到这条消息为止的故事，之后各自推进：", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = branchName,
                        onValueChange = { branchName = it },
                        label = { Text("分支名称（如：选择相信她）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (branchName.isNotBlank()) {
                            viewModel.createBranch(targetMsg.id, branchName)
                            showBranchDialog = null
                        }
                    },
                    enabled = branchName.isNotBlank()
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBranchDialog = null }) { Text("取消") }
            }
        )
    }

    // 消息编辑对话框
    editingMessage?.let { msg ->
        var editContent by remember { mutableStateOf(msg.content) }
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("编辑消息内容") },
            text = {
                OutlinedTextField(
                    value = editContent,
                    onValueChange = { editContent = it },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editMessage(msg.id, editContent)
                        editingMessage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("取消") }
            }
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ChatMessageItem(message: MessageEntity, fontSize: Int, relaxed: Boolean,
                            actionsEnabled: Boolean, gains: List<StoryItemGain>, links: List<ItemTextLink>,
                            displaySettings: com.aitavern.world.domain.model.ReplyDisplaySettings,
                            displayRules: List<StRegexScript>, displayDepth: Int?, onItem: (String) -> Unit, onBranch: () -> Unit, onRegenerate: (() -> Unit)?, onEdit: () -> Unit, onDelete: () -> Unit, onSpeak: (() -> Unit)? = null,
                            duoRules: List<StRegexScript> = emptyList(), onChoice: ((String) -> Unit)? = null,
                            specialFormats: Boolean = false, onFormatAction: ((String) -> Unit)? = null,
                            hasBackdrop: Boolean = false, cardUserName: String = "", onCardDraft: ((String) -> Unit)? = null,
                            gallery: GalleryReplyContext? = null) {
    val system = message.role == "SYSTEM" || message.role == "EVENT"
    val user = message.role == "USER"
    if (system) {
        Text(message.content, Modifier.fillMaxWidth().padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
        return
    }
    val colors = MaterialTheme.colorScheme
    val messageSpace = Modifier.fillMaxWidth().then(if (user) Modifier.padding(start = 28.dp) else Modifier)
    val panelColor = when {
        user -> colors.secondaryContainer
        else -> Color.Transparent
    }
    val panel = if (panelColor == Color.Transparent) Modifier else Modifier
        .clip(MaterialTheme.shapes.medium).background(panelColor)
    val padding = if (user) 14.dp else 2.dp
    Column(messageSpace.then(panel).padding(horizontal = padding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (user) Text("我", style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
        val cardTarget = com.aitavern.world.data.repository.CardScriptTarget(
            message.worldId, message.branchId, message.id, cardUserName)
        if (user) ReplyBody(message.content, displaySettings, fontSize, relaxed,
            scripts = displayRules, depth = displayDepth, role = MessageRole.USER, cardTarget = cardTarget)
        else ReplyBody(message.content, displaySettings, fontSize, relaxed, links,
            raw = (com.aitavern.world.domain.engine.worldstate.StoryProjector.metadata(message)["storyRawOutput"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: message.content,
            scripts = displayRules, depth = displayDepth,
            onItem = onItem, duoRules = duoRules, onChoice = onChoice, specialFormats = specialFormats, onFormatAction = onFormatAction,
            cardTarget = cardTarget,
            onCardDraft = onCardDraft, gallery = gallery, galleryWorld = message.worldId)
        if (!user && gains.isNotEmpty()) {
            Text("本幕获得", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (item in gains) AssistChip(onClick = { onItem("story:${item.key}") },
                    label = { Text("${item.name}${if (item.quality.isBlank()) "" else " · ${item.quality}"} ×${item.quantity}") },
                    leadingIcon = { Icon(AppIcons.Item, null, Modifier.size(18.dp)) })
            }
        }
        val metadata = com.aitavern.world.domain.engine.worldstate.StoryProjector.metadata(message)
        (metadata["storyNotice"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        FlowRow(verticalArrangement = Arrangement.Center) {
            if (onSpeak != null) IconButton(onClick = onSpeak, enabled = actionsEnabled) { Icon(Icons.Outlined.VolumeUp, "人物语音", Modifier.size(20.dp)) }
            IconButton(onClick = onBranch, enabled = actionsEnabled) { Icon(Icons.Outlined.AltRoute, "分支", Modifier.size(20.dp)) }
            if (onRegenerate != null) IconButton(onClick = onRegenerate, enabled = actionsEnabled) { Icon(Icons.Outlined.Refresh, "重生成", Modifier.size(20.dp)) }
            IconButton(onClick = onEdit, enabled = actionsEnabled) { Icon(Icons.Outlined.Edit, "编辑", Modifier.size(20.dp)) }
            IconButton(onClick = onDelete, enabled = actionsEnabled) { Icon(Icons.Outlined.Delete, "删除", Modifier.size(20.dp)) }
        }
        Text(TimeUtil.formatRelative(message.createdAt) +
            if ((metadata["storyStatus"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "ACCEPTED") " · 剧情记忆已保存" else "",
            style = MaterialTheme.typography.labelSmall, color = if (hasBackdrop) colors.onSurface else colors.onSurfaceVariant)
        if (!user) Divider(color = colors.outlineVariant)
    }
}

@Composable
internal fun ChatResponseActions(status: GenerationStatus, lastRole: String?, onRetry: () -> Unit, onContinue: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val statusText = when (status) {
            GenerationStatus.STREAMING -> "故事正在展开…"
            GenerationStatus.CANCELLED -> "已停止 · 收到的正文已保留"
            GenerationStatus.FAILED -> "生成失败 · 请查看提示后重试"
            else -> null
        }
        if (statusText == null) Spacer(Modifier.weight(1f))
        else Text(statusText, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (status == GenerationStatus.FAILED && lastRole == "USER") {
            TextButton(onClick = onRetry) { Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp)); Text("重试回复") }
        }
        if (status != GenerationStatus.STREAMING && lastRole == "ASSISTANT") {
            TextButton(onClick = onContinue) { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp)); Text("续写") }
        }
    }
}

@Composable
private fun StreamingMessageBubble(content: String, fontSize: Int, relaxed: Boolean,
                                   displaySettings: com.aitavern.world.domain.model.ReplyDisplaySettings,
                                   displayRules: List<StRegexScript>, duoRules: List<StRegexScript>, specialFormats: Boolean,
                                   gallery: GalleryReplyContext? = null, world: String? = null) {
    val modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp)
    Column(Modifier.fillMaxWidth().then(modifier), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("故事正在展开", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        ReplyBody(content, displaySettings, fontSize, relaxed, scripts = displayRules, depth = 0, streaming = true, duoRules = duoRules,
            specialFormats = specialFormats, gallery = gallery, galleryWorld = world)
    }
}

