package com.aitavern.world.presentation.ui.character

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.AddCoverPlaceholder
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.presentation.viewmodel.CharacterViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterListScreen(
    viewModel: CharacterViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onCharacterClick: (String) -> Unit,
    onCreatePerson: () -> Unit,
    embedded: Boolean = false
) {
    val tagModel: com.aitavern.world.presentation.viewmodel.TagViewModel = hiltViewModel()
    val tagCatalog by tagModel.catalog.collectAsState()
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val characters by viewModel.characters.collectAsState()
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val matchingCharacters = characters.filter { tagCatalog.matches("CHARACTER", it.id, selectedTag) && (it.name.contains(query.trim(), true) || it.tags.contains(query.trim(), true)) }
    var deleting by remember { mutableStateOf<CharacterEntity?>(null) }
    var coverTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val savingCover by viewModel.savingCover.collectAsState()
    val coverFeedback by viewModel.coverFeedback.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val chooseCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        coverTarget?.let { id -> uri?.let { viewModel.setCover(id, it) } }
        coverTarget = null
    }
    LaunchedEffect(coverFeedback) { coverFeedback?.let { snackbar.showSnackbar(it); viewModel.coverFeedback.value = null } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { Column {
            if (!embedded) SubpageToolbar(accent = TideAccent.LILAC,
                title = { Text("人物库", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, "返回") } },
                actions = { IconButton(onClick = onCreatePerson) { Icon(Icons.Default.PersonAdd, "新建人物") } }
            )
            com.aitavern.world.presentation.ui.common.ShelfSearch(query, { query = it }, "搜索人物")
            com.aitavern.world.presentation.ui.common.TagFilters(com.aitavern.world.data.entity.TagScope.CHARACTER, selectedTag, { selectedTag = it }, tagModel)
        } },
    ) { padding ->
        if (matchingCharacters.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Person,
                        null,
                        modifier = Modifier.size(80.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "人物库为空",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "在资料库新建可以跨世界使用的人物。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )

                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                    items(matchingCharacters, key = { it.id }) { character ->
                    CharacterCard(
                        character = character,
                        onClick = { onCharacterClick(character.id) },
                        onDelete = { deleting = character }, tagModel = tagModel,
                        coverEnabled = !savingCover, onChooseCover = {
                            coverTarget = character.id
                            try { chooseCover.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            catch (error: Exception) {
                                coverTarget = null
                                viewModel.coverFeedback.value = "无法打开图片选择器：${error.message.orEmpty()}"
                            }
                        },
                    )
                }
            }
        }
    }
    deleting?.let { character ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除人物「${character.name}」？") },
            text = { Text("人物资料及其世界关联将移除。") },
            confirmButton = { TextButton({ viewModel.deleteCharacter(character.id) {}; deleting = null }) { Text("删除") } },
            dismissButton = { TextButton({ deleting = null }) { Text("保留") } })
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CharacterCard(
    character: CharacterEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    coverEnabled: Boolean,
    onChooseCover: () -> Unit,
    tagModel: com.aitavern.world.presentation.viewmodel.TagViewModel,
) {
    var menu by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf(false) }
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val cover by com.aitavern.world.presentation.ui.common.rememberWorldCover(character.avatarPath)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (cover != null) androidx.compose.foundation.Image(cover!!, "${character.name}的封面",
                        modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else AddCoverPlaceholder(Modifier.fillMaxSize(), coverEnabled, onChooseCover, compact = true)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        character.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    com.aitavern.world.presentation.ui.common.TierHighlightedText(
                        com.aitavern.world.domain.model.CharacterProfile.plainDescription(character)
                            .ifBlank { character.personality }.ifBlank { "暂无人物设定" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, "${character.name}的更多操作") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text(if (character.avatarPath.isNullOrBlank()) "设置封面" else "更换封面") },
                            enabled = coverEnabled, onClick = { menu = false; onChooseCover() })
                        DropdownMenuItem(text = { Text("查看并编辑") }, onClick = { menu = false; onClick() })
                        DropdownMenuItem(text = { Text("编辑标签") }, onClick = { menu = false; tags = true })
                        DropdownMenuItem(text = { Text("删除人物") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
    }
    if (tags) com.aitavern.world.presentation.ui.common.TagDialog(tagModel, com.aitavern.world.data.entity.TagScope.CHARACTER, character.id) { tags = false }
}

