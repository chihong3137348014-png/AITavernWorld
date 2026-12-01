package com.aitavern.world.presentation.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.presentation.viewmodel.TagViewModel
import com.aitavern.world.data.entity.TagScope

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TagFilters(scope: TagScope, selected: String?, onSelect: (String?) -> Unit, model: TagViewModel = hiltViewModel(), iconManager: Boolean = false) {
    val loadedLabels by model.labels(scope).collectAsState()
    val labels = loadedLabels.orEmpty()
    var manage by remember(scope) { mutableStateOf(false) }
    LaunchedEffect(loadedLabels) { if (loadedLabels?.let { selected != null && selected !in it } == true) onSelect(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected == null, { onSelect(null) }, label = { Text("全部") }) }
            if (!iconManager) item { TextButton(onClick = { manage = true }) { Text("管理标签") } }
            items(labels, key = { it }) { label -> FilterChip(selected == label, { onSelect(if (selected == label) null else label) }, label = { Text(label) }) }
        }
        if (iconManager) IconButton(onClick = { manage = true }) { Icon(Icons.Outlined.Tune, "管理标签") }
    }
    if (manage) TagDialog(model, scope, sheet = iconManager, onDismiss = { manage = false })
}

@Composable
fun ItemTags(kind: String, id: String, model: TagViewModel = hiltViewModel()) {
    val catalog by model.catalog.collectAsState()
    var edit by remember { mutableStateOf(false) }
    TextButton(onClick = { edit = true }) { Text(catalog.tags(kind, id).joinToString(" · ").ifBlank { "添加标签" }, maxLines = 2) }
    if (edit) TagScope.from(kind)?.let { scope -> TagDialog(model, scope, id) { edit = false } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagChips(tags: List<String>) {
    if (tags.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        tags.forEach { tag ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small) {
                Text(tag, Modifier.padding(horizontal = 7.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagDialog(model: TagViewModel, scope: TagScope, id: String? = null, sheet: Boolean = false, onDismiss: () -> Unit) {
    val catalog by model.catalog.collectAsState()
    val loadedLabels by model.labels(scope).collectAsState()
    val labels = loadedLabels.orEmpty()
    val error by model.error.collectAsState()
    var name by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val fields: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(if (renaming == null) "新标签名称" else "修改标签名称") }, singleLine = true)
            Row {
                TextButton(onClick = { if (renaming == null) model.create(scope, name) else model.rename(scope, renaming!!, name); name = ""; renaming = null }, enabled = name.isNotBlank()) { Text(if (renaming == null) "创建标签" else "保存名称") }
                if (renaming != null) TextButton(onClick = { renaming = null; name = "" }) { Text("取消修改") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                if (labels.isEmpty()) item { Text("先创建一个标签，再为资料选择标签。") }
                items(labels, key = { it }) { label -> Row(Modifier.fillMaxWidth()) {
                    if (id != null) Checkbox(label in catalog.tags(scope.name, id), { model.toggle(scope, id, label) }, Modifier.semantics { contentDescription = label })
                    Text(label, Modifier.weight(1f).padding(top = 14.dp))
                    if (id == null) {
                        TextButton(onClick = { renaming = label; name = label }) { Text("改名") }
                        TextButton(onClick = { deleting = label }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    }
                } }
            }
        }
    }
    if (sheet) ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("管理标签", style = MaterialTheme.typography.titleLarge)
            fields()
            TextButton(onClick = onDismiss) { Text("完成") }
        }
    } else AlertDialog(onDismissRequest = onDismiss, title = { Text(if (id == null) "管理标签" else "选择标签") },
        text = fields, confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } })
    deleting?.let { label -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除标签「$label」？") },
        text = { Text("会从这一类资料上移除这个标签，资料本身保留。") },
        confirmButton = { TextButton(onClick = { model.delete(scope, label); deleting = null }) { Text("删除标签") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("保留") } }) }
}
