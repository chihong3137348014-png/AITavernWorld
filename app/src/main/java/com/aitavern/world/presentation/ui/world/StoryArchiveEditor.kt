package com.aitavern.world.presentation.ui.world

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.StorySnapshot
import com.aitavern.world.domain.model.StoryUpdate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

@Composable
internal fun StoryArchiveEditor(snapshot: StorySnapshot, update: StoryUpdate, busy: Boolean, error: String?,
    onClose: () -> Unit, onSave: (StoryUpdate) -> Unit) {
    val person = update.npcs.firstOrNull()
    val place = update.locations.firstOrNull()
    val calendar = update.calendar
    val fact = update.facts.entries.firstOrNull()
    val title = when {
        person != null -> "人物档案"
        place != null -> "地点档案"
        calendar != null -> "世界日历"
        else -> "编辑世界事实"
    }
    var name by remember(update) { mutableStateOf(person?.name ?: place?.name ?: calendar?.name ?: fact?.key.orEmpty()) }
    var description by remember(update) { mutableStateOf(person?.description ?: place?.description ?: calendar?.rules ?:
        ((fact?.value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fact?.value?.toString().orEmpty())) }
    var extra by remember(update) { mutableStateOf(person?.personality ?: calendar?.date.orEmpty()) }
    var details by remember(update) { mutableStateOf(person?.details.orEmpty()) }
    var reference by remember(update) { mutableStateOf(person?.locationKey ?: place?.parentKey) }
    var choosePlace by remember(update) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("名称") }, singleLine = true,
                    readOnly = fact != null, enabled = !busy, modifier = Modifier.fillMaxWidth())
                if (person != null || calendar != null) OutlinedTextField(extra, { extra = it },
                    label = { Text(if (calendar != null) "当前剧情日期" else "性格") }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text(when {
                    calendar != null -> "历法说明"
                    fact != null -> "内容"
                    else -> "描述"
                }) }, minLines = 2, enabled = !busy, modifier = Modifier.fillMaxWidth())
                details.forEach { (label, value) ->
                    OutlinedTextField(value, { details = details + (label to it.take(1200)) }, label = { Text(label) },
                        minLines = 2, enabled = !busy, modifier = Modifier.fillMaxWidth())
                }
                if (person != null || place != null) Box {
                    OutlinedButton(onClick = { choosePlace = true }, enabled = !busy) {
                        val locationName = reference?.let(snapshot.locations::get)?.name
                        Text(if (person != null) "所在地点 · ${locationName ?: "未指定"}" else "上一级地点 · ${locationName ?: "世界地图"}")
                    }
                    DropdownMenu(expanded = choosePlace, onDismissRequest = { choosePlace = false }) {
                        DropdownMenuItem(text = { Text(if (person != null) "未指定" else "世界地图") },
                            onClick = { reference = null; choosePlace = false })
                        snapshot.locations.values.filter { it.key != place?.key }.forEach { location ->
                            DropdownMenuItem(text = { Text(location.name.orEmpty()) },
                                onClick = { reference = location.key; choosePlace = false })
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = !busy && name.isNotBlank() && (calendar == null || extra.isNotBlank()), onClick = {
                val edited = when {
                    person != null -> StoryUpdate(npcs = listOf(person.copy(name = name.trim(), description = description,
                        personality = extra, locationKey = reference.orEmpty(), details = details)))
                    place != null -> StoryUpdate(locations = listOf(place.copy(name = name.trim(), description = description,
                        parentKey = reference.orEmpty())))
                    calendar != null -> StoryUpdate(calendar = calendar.copy(name = name.trim(), date = extra.trim(), rules = description))
                    fact != null -> {
                        val value = if ((fact.value as? JsonPrimitive)?.isString == true) JsonPrimitive(description)
                        else runCatching { Json.parseToJsonElement(description) }.getOrElse { JsonPrimitive(description) }
                        StoryUpdate(facts = mapOf(fact.key to value))
                    }
                    else -> update
                }
                onSave(edited)
            }) { Text(if (busy) "正在保存…" else "保存") }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("取消") } })
}
