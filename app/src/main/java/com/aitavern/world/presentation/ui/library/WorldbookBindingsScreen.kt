package com.aitavern.world.presentation.ui.library

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.WorldbookBindingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldbookBindingsScreen(onBack: () -> Unit, model: WorldbookBindingsViewModel = hiltViewModel()) {
    val worlds by model.worlds.collectAsState(); val selected by model.selected.collectAsState()
    val name by model.name.collectAsState(); val loading by model.loading.collectAsState()
    val saving by model.saving.collectAsState(); val error by model.error.collectAsState()
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.BLUE, title = { Text("选择使用世界") }, navigationIcon = {
        IconButton(onClick = onBack, enabled = !saving) { Icon(AppIcons.Back, "返回世界书") }
    }) }, bottomBar = { Surface { Column(Modifier.navigationBarsPadding().padding(20.dp)) {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { model.save(onBack) }, enabled = !loading && !saving, modifier = Modifier.fillMaxWidth()) {
            Text(if (saving) "正在保存…" else "保存选择")
        }
    } } }) { padding -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(name, style = MaterialTheme.typography.headlineSmall); Text("可以选择多个世界。共用同一份设定，修改条目会同步到所有关联世界；取消选择只移除该世界的使用。") }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (worlds.isEmpty() && !loading) item { Text("还没有世界。世界书会继续保存在资料库。") }
        items(worlds, key = { it.id }) { world -> Card(Modifier.fillMaxWidth().toggleable(value = world.id in selected,
            enabled = !saving && !loading, role = Role.Checkbox, onValueChange = { model.toggle(world.id) })) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(world.id in selected, onCheckedChange = null); Spacer(Modifier.width(12.dp)); Text(world.name)
            }
        } }
    } }
}
