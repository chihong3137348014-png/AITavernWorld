package com.aitavern.world.presentation.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.aitavern.world.domain.model.WorkshopDraft
import com.aitavern.world.presentation.ui.character.CharacterDetailScreen
import com.aitavern.world.presentation.ui.character.CharacterListScreen
import com.aitavern.world.presentation.ui.chat.ChatScreen
import com.aitavern.world.presentation.ui.common.WithWorldTierRules
import com.aitavern.world.presentation.ui.settings.SettingsScreen
import com.aitavern.world.presentation.ui.world.WorldDetailScreen
import com.aitavern.world.presentation.ui.world.WorldListScreen
import com.aitavern.world.presentation.viewmodel.CharacterViewModel
import com.aitavern.world.presentation.viewmodel.ChatViewModel
import com.aitavern.world.presentation.viewmodel.SettingsViewModel
import com.aitavern.world.presentation.ui.module.ModuleListScreen
import com.aitavern.world.presentation.ui.module.ModuleDetailScreen
import com.aitavern.world.presentation.ui.module.ShopScreen
import com.aitavern.world.presentation.viewmodel.ModuleViewModel
import com.aitavern.world.presentation.viewmodel.WorldViewModel
import com.aitavern.world.presentation.ui.workshop.WorkshopScreen

private const val WORLDBOOK_ENTRY_ROUTE = "worldbook-entry?world={world}&book={book}&entry={entry}&builtin={builtin}"

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(navController: NavHostController) {
    val entry by navController.currentBackStackEntryAsState()
    val selected = MainDestination.fromRoute(entry?.destination?.route)
    fun openSettings() { navController.navigate("settings") { launchSingleTop = true } }
    fun openPromptManagement() { navController.navigate("prompt-management") { launchSingleTop = true } }
    fun openWorldbook(worldId: String = "", bookId: String = "", builtin: String = "") {
        navController.navigate("worldbooks?world=${android.net.Uri.encode(worldId)}&book=${android.net.Uri.encode(bookId)}&builtin=${android.net.Uri.encode(builtin)}")
    }
    fun openInventory(worldId: String, branchId: String = "") {
        navController.navigate("inventory/$worldId?branch=${android.net.Uri.encode(branchId)}")
    }
    fun openItem(worldId: String, itemId: String, branchId: String = "", messageId: String = "") {
        navController.navigate("item/$worldId?item=${android.net.Uri.encode(itemId)}&branch=${android.net.Uri.encode(branchId)}&message=${android.net.Uri.encode(messageId)}")
    }
    fun openAtlas(worldId: String, kind: String, branch: String = "", record: String = "") {
        navController.navigate("atlas/$worldId?kind=${android.net.Uri.encode(kind)}&branch=${android.net.Uri.encode(branch)}&record=${android.net.Uri.encode(record)}")
    }
    fun openPeople(worldId: String, branch: String = "", person: String = "", mode: String = "") {
        navController.navigate("people/$worldId?branch=${android.net.Uri.encode(branch)}&person=${android.net.Uri.encode(person)}&mode=${android.net.Uri.encode(mode)}")
    }
    fun openGameplay(worldId: String, kind: String, branch: String = "", mode: String = "", item: String = "") {
        if (kind == "PEOPLE_PANEL") { openPeople(worldId, branch); return }
        if (kind == "QUEST") {
            navController.navigate("quests/$worldId?branch=${android.net.Uri.encode(branch)}")
            return
        }
        if (kind in com.aitavern.world.data.repository.AtlasKinds.names) {
            openAtlas(worldId, kind, branch); return
        }
        navController.navigate("gameplay/$worldId?kind=${android.net.Uri.encode(kind)}&branch=${android.net.Uri.encode(branch)}&mode=${android.net.Uri.encode(mode)}&item=${android.net.Uri.encode(item)}")
    }
    fun openSpecialFormats(worldId: String, model: WorldViewModel) {
        model.getActiveBranchForWorld(worldId) { branch ->
            branch?.let {
                navController.navigate("chat/$worldId/${it.id}")
                navController.currentBackStackEntry?.savedStateHandle?.set("openSpecialFormats", true)
            }
        }
    }
    fun openGallery(world: String = "", collect: Boolean = false, type: String = "", target: String = "") {
        navController.navigate("gallery?world=${android.net.Uri.encode(world)}&collect=$collect&type=${android.net.Uri.encode(type)}&target=${android.net.Uri.encode(target)}")
    }
    fun navigateMain(destination: MainDestination, libraryTab: Int = -1) {
        if (destination == selected && libraryTab < 0) return
        val route = if (destination == MainDestination.LIBRARY && libraryTab >= 0) "library?tab=$libraryTab" else destination.route
        navController.navigate(route) {
            popUpTo("worlds") { saveState = true }
            launchSingleTop = true
            // World always opens the bookshelf. Other roots restore their prior UI state;
            // an explicit workshop shortcut must open its requested library category.
            restoreState = destination != MainDestination.WORLDS && libraryTab < 0
        }
    }
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = {
        selected?.let { MainNavigationBar(it) { destination -> navigateMain(destination) } }
    }) { padding ->
    NavHost(
        navController = navController,
        startDestination = "worlds",
        modifier = Modifier.padding(padding).consumeWindowInsets(padding)
    ) {
        // World List (Home)
        composable("worlds") {
            val viewModel: WorldViewModel = hiltViewModel()
            WorldListScreen(
                viewModel = viewModel,
                onWorldClick = { worldId -> navController.navigate("world/$worldId") },
                onNavigateToSettings = { openSettings() },
                onCreateWorld = { navigateMain(MainDestination.WORKSHOP) },
                onNavigateToChat = { worldId, branchId -> navController.navigate("chat/$worldId/$branchId") }
            )
        }

        composable("worlds/new") {
            com.aitavern.world.presentation.ui.world.WorldCreateScreen(onBack = { navController.popBackStack() },
                onCreated = { id ->
                    navController.navigate("worlds") { popUpTo("worlds"); launchSingleTop = true }
                    navController.navigate("world/$id")
                })
        }

        // World Detail
        composable(
            route = "world/{worldId}",
            arguments = listOf(navArgument("worldId") { type = NavType.StringType })
        ) { backStackEntry ->
            val worldId = backStackEntry.arguments?.getString("worldId") ?: return@composable
            val viewModel: WorldViewModel = hiltViewModel()
            WithWorldTierRules(worldId) { WorldDetailScreen(
                worldId = worldId,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onEnterChat = { wId, opening -> viewModel.getActiveBranchForWorld(wId) { branch ->
                    branch?.let {
                        navController.navigate("chat/$wId/${it.id}")
                        if (opening != null) navController.currentBackStackEntry?.savedStateHandle?.set("overviewOpening", opening)
                    }
                } },
                onNavigateToCharacters = { navController.navigate("characters") },
                onNavigateToModules = { navController.navigate("modules?world=$worldId") },
                onOpenShop = { wId -> navController.navigate("shop/$wId") },
                onOpenInventory = { wId -> navController.navigate("inventory/$wId") },
                onOpenWorldbook = { wId -> openWorldbook(worldId = wId) },
                onOpenGameplay = { type ->
                    if (type == "SPECIAL_FORMATS") openSpecialFormats(worldId, viewModel) else openGameplay(worldId, type)
                },
                onEditWorld = { navController.navigate("world/$worldId/edit") },
                onOpenCharacter = { id -> navController.navigate("character/$id?world=$worldId") },
            ) }
        }

        composable("world/{worldId}/edit", arguments = listOf(navArgument("worldId") { type = NavType.StringType })) { entry ->
            val worldId = entry.arguments?.getString("worldId") ?: return@composable
            val parent = remember(entry) { navController.getBackStackEntry("world/$worldId") }
            val model: WorldViewModel = hiltViewModel(parent)
            com.aitavern.world.presentation.ui.world.WorldEditScreen(worldId, model,
                onBindGallery = { openGallery(worldId, type = "WORLD", target = worldId) }) { navController.popBackStack() }
        }

        // Chat Screen
        composable(
            route = "chat/{worldId}/{branchId}",
            arguments = listOf(
                navArgument("worldId") { type = NavType.StringType },
                navArgument("branchId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val worldId = backStackEntry.arguments?.getString("worldId") ?: return@composable
            val branchId = backStackEntry.arguments?.getString("branchId") ?: return@composable
            val viewModel: ChatViewModel = hiltViewModel()
            val journeyDraft by backStackEntry.savedStateHandle.getStateFlow("journeyDraft", "").collectAsState()
            val usedItem by backStackEntry.savedStateHandle.getStateFlow("usedItemMessageId", "").collectAsState()
            val formats by backStackEntry.savedStateHandle.getStateFlow("openSpecialFormats", false).collectAsState()
            WithWorldTierRules(worldId) { ChatScreen(
                overviewOpening = backStackEntry.savedStateHandle.get<Int>("overviewOpening"),
                onOverviewOpeningHandled = { backStackEntry.savedStateHandle.remove<Int>("overviewOpening") },
                openFormats = formats,
                onFormatsOpened = { backStackEntry.savedStateHandle["openSpecialFormats"] = false },
                worldId = worldId,
                branchId = branchId,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenShop = { wId -> navController.navigate("shop/$wId") },
                onOpenInventory = { wId -> openInventory(wId, branchId) },
                onOpenWorldbook = { wId -> openWorldbook(worldId = wId) },
                onOpenGameplay = { type -> openGameplay(worldId, type, branchId) },
                suggestedInput = journeyDraft, onSuggestedInputHandled = { backStackEntry.savedStateHandle["journeyDraft"] = "" },
                usedItemMessageId = usedItem, onUsedItemHandled = { backStackEntry.savedStateHandle["usedItemMessageId"] = "" },
                onStoryChanged = { id -> navController.navigate("chat/$worldId/$id") {
                    popUpTo("chat/$worldId/$branchId") { inclusive = true }
                } },
                onOpenItem = { itemId, messageId -> openItem(worldId, itemId, branchId, messageId) },
                onOpenDuoPreset = { navController.navigate("presets?edit=${com.aitavern.world.data.repository.DuoPreset.ID}") },
                onManagePrompts = ::openPromptManagement,
                onOpenConnections = { openSettings() },
                onOpenGalleryIndex = { openGallery(worldId, collect = true) },
            ) }
        }

        composable("atlas/{worldId}?kind={kind}&branch={branch}&record={record}", arguments = listOf(
            navArgument("worldId") { type = NavType.StringType }, navArgument("kind") { type = NavType.StringType },
            navArgument("branch") { type = NavType.StringType; defaultValue = "" },
            navArgument("record") { type = NavType.StringType; defaultValue = "" }
        )) { atlasEntry ->
            val world = atlasEntry.arguments?.getString("worldId").orEmpty()
            val kind = atlasEntry.arguments?.getString("kind").orEmpty()
            com.aitavern.world.presentation.ui.module.AtlasScreen(onBack = { navController.popBackStack() },
                onOpen = { record, branch -> openAtlas(world, kind, branch, record) },
                onBindGallery = { record -> openGallery(world, type = "LOCATION", target = record) })
        }

        composable("people/{worldId}?branch={branch}&person={person}&mode={mode}", arguments = listOf(
            navArgument("worldId") { type = NavType.StringType }, navArgument("branch") { type = NavType.StringType; defaultValue = "" },
            navArgument("person") { type = NavType.StringType; defaultValue = "" }, navArgument("mode") { type = NavType.StringType; defaultValue = "" }
        )) { peopleEntry ->
            val worldId = peopleEntry.arguments?.getString("worldId").orEmpty()
            WithWorldTierRules(worldId) {
                com.aitavern.world.presentation.ui.module.PeoplePanelScreen(onBack = { navController.popBackStack() },
                    onOpen = { person, branch, mode -> openPeople(worldId, branch, person, mode) })
            }
        }

        // Character Library
        composable("characters") {
            val viewModel: CharacterViewModel = hiltViewModel()
            CharacterListScreen(
                viewModel = viewModel,
                onCharacterClick = { characterId -> navController.navigate("character/$characterId") },
                onNavigateBack = { navController.popBackStack() },
                onCreatePerson = { navController.navigate("workshop/create/CHARACTER") }
            )
        }

        // Character Detail/Edit
        composable(
            route = "character/{characterId}?world={world}",
            arguments = listOf(navArgument("characterId") { type = NavType.StringType },
                navArgument("world") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val characterId = backStackEntry.arguments?.getString("characterId") ?: return@composable
            val viewModel: CharacterViewModel = hiltViewModel()
            WithWorldTierRules(backStackEntry.arguments?.getString("world")?.takeIf(String::isNotBlank)) { CharacterDetailScreen(
                characterId = characterId,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onReadBook = { navController.navigate("character-book/$characterId") },
            ) }
        }

        // Settings
        composable("settings") {
            val viewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onDiagnostics = { navController.navigate("diagnostics") }
            )
        }

        composable("diagnostics") {
            com.aitavern.world.presentation.ui.settings.DiagnosticsScreen(onBack = { navController.popBackStack() },
                onManagePrompts = ::openPromptManagement)
        }

        composable("gallery?world={world}&collect={collect}&type={type}&target={target}", arguments = listOf(
            navArgument("world") { type = NavType.StringType; defaultValue = "" },
            navArgument("collect") { type = NavType.BoolType; defaultValue = false },
            navArgument("type") { type = NavType.StringType; defaultValue = "" },
            navArgument("target") { type = NavType.StringType; defaultValue = "" },
        )) { entry ->
            val args = entry.arguments ?: return@composable
            com.aitavern.world.presentation.ui.library.GalleryScreen(collectibles = args.getBoolean("collect"),
                world = args.getString("world")?.takeIf(String::isNotBlank),
                target = com.aitavern.world.data.entity.GalleryTarget.entries.firstOrNull { it.name == args.getString("type") },
                targetId = args.getString("target")?.takeIf(String::isNotBlank), onBack = { navController.popBackStack() })
        }

        composable("library?tab={tab}", arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = -1 })) { libraryEntry ->
            com.aitavern.world.presentation.ui.library.LibraryScreen(
                onCreatePerson = { navController.navigate("workshop/create/CHARACTER") },
                onCreateWorldbook = { navController.navigate("workshop/create/${WorkshopDraft.WORLDBOOK}") },
                onCharacterClick = { id -> navController.navigate("character/$id") },
                onSettings = { openSettings() },
                onPresets = { id -> navController.navigate("presets?edit=$id") },
                onReadWorldbook = { bookId, worldId -> openWorldbook(worldId, bookId) },
                onOpenCardWorld = { world, branch -> navController.navigate("chat/$world/$branch") },
                initialTab = libraryEntry.arguments?.getInt("tab") ?: -1,
                onManageBook = { navController.navigate("worldbook-worlds/$it") }
            )
        }

        composable("worldbook-worlds/{book}", arguments = listOf(navArgument("book") { type = NavType.StringType })) {
            com.aitavern.world.presentation.ui.library.WorldbookBindingsScreen(onBack = { navController.popBackStack() })
        }

        composable("worldbooks?world={world}&book={book}&builtin={builtin}", arguments = listOf(
            navArgument("world") { type = NavType.StringType; defaultValue = "" },
            navArgument("book") { type = NavType.StringType; defaultValue = "" },
            navArgument("builtin") { type = NavType.StringType; defaultValue = "" }
        )) { bookEntry ->
            com.aitavern.world.presentation.ui.library.WorldbookReaderScreen(
                onBack = { navController.popBackStack() },
                onCreateWorld = { navigateMain(MainDestination.WORKSHOP) },
                onOpenBuiltIn = { worldId -> openWorldbook(worldId, builtin = com.aitavern.world.data.repository.MistWorld.ID) },
                onOpenSavedBook = { bookId, worldId -> openWorldbook(worldId, bookId) },
                onOpenEntry = { id ->
                    val args = bookEntry.arguments
                    navController.navigate("worldbook-entry?world=${android.net.Uri.encode(args?.getString("world").orEmpty())}&book=${android.net.Uri.encode(args?.getString("book").orEmpty())}&entry=${android.net.Uri.encode(id)}&builtin=${android.net.Uri.encode(args?.getString("builtin").orEmpty())}")
                },
                onBookSettings = { id -> navController.navigate("worldbook-settings/${android.net.Uri.encode(id)}") }
            )
        }

        composable(WORLDBOOK_ENTRY_ROUTE, arguments = listOf(
            navArgument("world") { type = NavType.StringType; defaultValue = "" },
            navArgument("book") { type = NavType.StringType; defaultValue = "" },
            navArgument("entry") { type = NavType.StringType; defaultValue = "" },
            navArgument("builtin") { type = NavType.StringType; defaultValue = "" }
        )) {
            val model: com.aitavern.world.presentation.viewmodel.WorldbookEditViewModel = hiltViewModel()
            var settingsPath by rememberSaveable { mutableStateOf("") }
            fun backSetting() { settingsPath = settingsPath.substringBeforeLast('/', "") }
            BackHandler(settingsPath.isNotEmpty()) { backSetting() }
            if (settingsPath.isEmpty())
                com.aitavern.world.presentation.ui.library.WorldbookEntryScreen(model, onBack = { navController.popBackStack() },
                    onSettings = { settingsPath = it })
            else com.aitavern.world.presentation.ui.library.WorldbookEntrySettingsScreen(model,
                settingsPath.substringAfterLast('/'), onBack = { backSetting() }, onSection = { settingsPath += "/$it" })
        }
        composable("worldbook-settings/{book}", arguments = listOf(
            navArgument("book") { type = NavType.StringType }, navArgument("kind") { type = NavType.StringType; defaultValue = "book" }
        )) {
            val model: com.aitavern.world.presentation.viewmodel.WorldbookEditViewModel = hiltViewModel()
            com.aitavern.world.presentation.ui.library.WorldbookBookSettingsScreen(model, onBack = { navController.popBackStack() })
        }

        composable("presets?edit={edit}", arguments = listOf(navArgument("edit") { type = NavType.StringType; defaultValue = "" })) { presetEntry ->
            com.aitavern.world.presentation.ui.library.PresetListScreen(onBack = { navController.popBackStack() },
                initialEditId = presetEntry.arguments?.getString("edit").orEmpty())
        }
        composable("prompt-management") {
            com.aitavern.world.presentation.ui.library.PresetListScreen(
                onBack = { navController.popBackStack() }, managePrompts = true)
        }

        // Modules
        composable("modules?world={world}", arguments = listOf(navArgument("world") { type = NavType.StringType; defaultValue = "" })) { moduleEntry ->
            ModuleListScreen(
                onSettings = { openSettings() },
                onModuleClick = { moduleId ->
                    val worldId = moduleEntry.arguments?.getString("world").orEmpty()
                    navController.navigate("module/${android.net.Uri.encode(moduleId)}?world=${android.net.Uri.encode(worldId)}")
                }
            )
        }
        composable("module/{moduleId}?world={world}", arguments = listOf(
            navArgument("moduleId") { type = NavType.StringType },
            navArgument("world") { type = NavType.StringType; defaultValue = "" }
        )) { moduleEntry ->
            val worlds: WorldViewModel = hiltViewModel()
            ModuleDetailScreen(
                moduleId = moduleEntry.arguments?.getString("moduleId").orEmpty(),
                initialWorldId = moduleEntry.arguments?.getString("world")?.takeIf { it.isNotBlank() },
                onBack = { navController.popBackStack() },
                onCreateWorld = { navigateMain(MainDestination.WORKSHOP) },
                onOpenShop = { worldId -> navController.navigate("shop/$worldId") },
                onOpenInventory = { worldId -> navController.navigate("inventory/$worldId") },
                onOpenGameplay = { worldId, type ->
                    if (type == "SPECIAL_FORMATS") openSpecialFormats(worldId, worlds) else openGameplay(worldId, type)
                }
            )
        }

        composable("workshop") {
            WorkshopScreen(onSettings = { openSettings() },
                onCreateKind = { navController.navigate("workshop/create/$it") },
                onCreateManualWorld = { navController.navigate("worlds/new") },
                onLibrary = { tab -> navigateMain(MainDestination.LIBRARY, tab) })
        }

        composable("workshop/create/{kind}", arguments = listOf(navArgument("kind") { type = NavType.StringType })) {
            com.aitavern.world.presentation.ui.workshop.WorkshopCreateScreen(onBack = { navController.popBackStack() }, onSettings = { openSettings() },
                onOpen = { kind, id ->
                    when (kind) {
                        "WORLD" -> navController.navigate("world/$id")
                        "CHARACTER" -> navController.navigate("character/$id")
                        WorkshopDraft.WORLDBOOK -> openWorldbook(bookId = id)
                        "MODULE" -> navController.navigate("module/$id?world=")
                        else -> Unit
                    }
                })
        }

        composable("character-book/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            com.aitavern.world.presentation.ui.character.CharacterBookScreen(entry.arguments!!.getString("id")!!, onBack = { navController.popBackStack() })
        }

        // Shop Module Screen
        composable(
            route = "shop/{worldId}",
            arguments = listOf(navArgument("worldId") { type = NavType.StringType })
        ) { backStackEntry ->
            val worldId = backStackEntry.arguments?.getString("worldId") ?: return@composable
            ShopScreen(
                worldId = worldId,
                onOpenInventory = { navController.navigate("inventory/$worldId") },
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable("quests/{worldId}?branch={branch}", arguments = listOf(navArgument("worldId") { type = NavType.StringType },
            navArgument("branch") { type = NavType.StringType; defaultValue = "" })) { entry ->
            val worldId = entry.arguments?.getString("worldId") ?: return@composable
            com.aitavern.world.presentation.ui.module.QuestScreen(worldId, entry.arguments?.getString("branch"),
                onBack = { navController.popBackStack() })
        }
        composable("inventory/{worldId}?branch={branch}", arguments = listOf(navArgument("worldId") { type = NavType.StringType },
            navArgument("branch") { type = NavType.StringType; defaultValue = "" })) { entry ->
            val worldId = entry.arguments?.getString("worldId") ?: return@composable
            WithWorldTierRules(worldId) {
                com.aitavern.world.presentation.ui.module.InventoryScreen(worldId, entry.arguments?.getString("branch"),
                    onOpenItem = { itemId, branch -> openItem(worldId, itemId, branch.orEmpty()) }, onBack = { navController.popBackStack() })
            }
        }
        composable("item/{worldId}?item={item}&branch={branch}&message={message}", arguments = listOf(
            navArgument("worldId") { type = NavType.StringType }, navArgument("item") { type = NavType.StringType },
            navArgument("branch") { type = NavType.StringType; defaultValue = "" }, navArgument("message") { type = NavType.StringType; defaultValue = "" }
        )) { entry ->
            val worldId = entry.arguments?.getString("worldId") ?: return@composable
            WithWorldTierRules(worldId) {
                com.aitavern.world.presentation.ui.module.ItemDetailScreen(onBack = { navController.popBackStack() },
                    onInventory = { branch -> openInventory(worldId, branch.orEmpty()) },
                    onUse = { item, branch -> openGameplay(worldId, "INVENTORY", branch.orEmpty(), "use", item) },
                    onGuide = { openWorldbook(worldId = worldId) })
            }
        }
        composable("gameplay/{worldId}?kind={kind}&branch={branch}&mode={mode}&item={item}", arguments = listOf(
            navArgument("worldId") { type = NavType.StringType }, navArgument("kind") { type = NavType.StringType },
            navArgument("branch") { type = NavType.StringType; defaultValue = "" }, navArgument("mode") { type = NavType.StringType; defaultValue = "" },
            navArgument("item") { type = NavType.StringType; defaultValue = "" }
        )) { entry ->
            val worldId = entry.arguments?.getString("worldId") ?: return@composable
            val type = entry.arguments?.getString("kind").orEmpty()
            com.aitavern.world.presentation.ui.module.GameplayScreen(onBack = { navController.popBackStack() },
                onUseSaved = { branch, message ->
                    val route = "chat/$worldId/$branch"
                    if (!navController.popBackStack(route, false)) navController.navigate(route) {
                        popUpTo(entry.destination.id) { inclusive = true }; launchSingleTop = true
                    }
                    navController.getBackStackEntry(route).savedStateHandle["usedItemMessageId"] = message
                },
                onOpen = { mode, item, branch -> openGameplay(worldId, type, branch.orEmpty(), mode, item) },
                onItem = { item, branch -> openItem(worldId, item, branch.orEmpty()) },
                onChat = { branch ->
                    if (!branch.isNullOrBlank()) {
                        val route = "chat/$worldId/$branch"
                        if (!navController.popBackStack(route, false)) navController.navigate(route) { launchSingleTop = true }
                        navController.getBackStackEntry(route).savedStateHandle["journeyDraft"] = "请承接已经保存的旅程行动和当前世界状态，展开下一段连贯的长篇剧情。自然描写环境与行动后果，停在我可以参与的节点；已结算的物品与资源沿用记录。"
                    }
                })
        }
    }
    }
}
