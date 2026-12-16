package com.aitavern.world.presentation.ui.world

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.StoryCalendar
import com.aitavern.world.domain.model.StoryLocation
import com.aitavern.world.domain.model.StorySnapshot
import com.aitavern.world.domain.model.StoryUpdate
import com.aitavern.world.presentation.ui.common.*
import kotlinx.serialization.json.*

private fun readable(value: JsonElement): String = when (value) {
    JsonNull -> "未知"
    is JsonPrimitive -> value.content
    is JsonArray -> value.joinToString("、") { readable(it) }
    is JsonObject -> value.entries.joinToString("；") { "${it.key}：${readable(it.value)}" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryMemoryView(snapshot: StorySnapshot, modifier: Modifier = Modifier, initialTab: Int = 0,
    onEdit: ((StoryUpdate) -> Unit)? = null, busy: Boolean = false, onGenerateCalendar: (() -> Unit)? = null,
    overCover: Boolean = false, worldId: String? = null) {
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    var selectedPlace by rememberSaveable { mutableStateOf<String?>(null) }
    val parent = selectedPlace?.let(snapshot.locations::get)
    val titles = listOf("人物", "地点", "事实", "编年史") + listOfNotNull("图鉴".takeIf { worldId != null })
    val accent = when (tab) {
        0 -> TideAccent.LILAC
        1 -> TideAccent.BLUE
        2 -> TideAccent.MINT
        else -> TideAccent.APRICOT
    }
    Column(modifier.fillMaxSize()) {
        val scheme = MaterialTheme.colorScheme
        Surface(color = if (overCover) Color.Transparent else scheme.background, contentColor = scheme.onBackground) {
            ShelfTabs(titles, tab, accent) { tab = it }
        }
        if (tab == 4 && worldId != null) {
            com.aitavern.world.presentation.ui.library.GalleryScreen(collectibles = true, world = worldId, embedded = true)
        } else LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val recentNotices = snapshot.notices.takeLast(3)
            val notices = recentNotices.groupingBy { it }.eachCount().toList()
            notices.forEach { (notice, count) -> item {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                    Text(if (count == 1) notice else "$notice（${count} 次）", Modifier.fillMaxWidth().padding(16.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            } }
            when (tab) {
                0 -> {
                    if (snapshot.people.isEmpty()) item { SubpagePanel(accent) {
                        StoryEmptyState(Icons.Outlined.People, "等故事里的人物登场", "AI 提供有效的剧情变化后，人物档案会保存在这里。")
                    } }
                    items(snapshot.people.values.toList().reversed(), key = { it.key }) { person ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(person.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                                person.locationKey?.let { Text("所在地点 · ${snapshot.locations[it]?.name ?: "未知"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                                person.description?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                                person.personality?.takeIf(String::isNotBlank)?.let { Text("性格 · $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                val tracked = snapshot.relations.trackedFields(person.key)
                                person.details.filterKeys { it !in tracked }.forEach { (label, value) ->
                                    if (value.isNotBlank()) Text("$label · $value", style = MaterialTheme.typography.bodyMedium)
                                }
                                val otherState = JsonObject(person.state.filterKeys { it !in tracked })
                                if (otherState.isNotEmpty()) Text("当前状态 · ${readable(otherState)}", style = MaterialTheme.typography.bodyMedium)
                                RelationshipProfile(snapshot.relations, person.key)
                                if (onEdit != null) TextButton(onClick = { onEdit(StoryUpdate(npcs = listOf(person))) },
                                    enabled = !busy) { Text("编辑人物") }
                            }
                        }
                    }
                }
                1 -> {
                    if (parent != null || onEdit != null) item { SubpagePanel(accent) {
                        if (parent != null) {
                            TextButton(onClick = { selectedPlace = parent.parentKey }) {
                                Text("返回 · ${parent.parentKey?.let(snapshot.locations::get)?.name ?: "世界地图"}")
                            }
                            Text(parent.name.orEmpty(), style = MaterialTheme.typography.titleLarge)
                            parent.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            if (onEdit != null) TextButton(onClick = { onEdit(StoryUpdate(locations = listOf(parent))) },
                                enabled = !busy) { Text("编辑这个地点") }
                        }
                        if (onEdit != null) OutlinedButton(onClick = {
                            onEdit(StoryUpdate(locations = listOf(StoryLocation("place-${java.util.UUID.randomUUID()}", parentKey = parent?.key))))
                        }, enabled = !busy) { Text(if (parent == null) "添加地点" else "添加下级地点") }
                    } }
                    if (snapshot.locations.isEmpty()) item { SubpagePanel(accent) {
                        StoryEmptyState(Icons.Outlined.Place, "地图正慢慢展开", "故事中已记录的地点会出现在这里。")
                    } }
                    val children = snapshot.locations.values.filter { it.parentKey == parent?.key }.asReversed()
                    items(children, key = { it.key }) { place ->
                        val count = snapshot.locations.values.count { it.parentKey == place.key }
                        Card(onClick = { selectedPlace = place.key },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(place.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                                if (!place.description.isNullOrBlank()) Text(place.description, style = MaterialTheme.typography.bodyMedium)
                                if (count > 0) Text("$count 个下级地点", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                2 -> {
                    if (snapshot.facts.isEmpty()) item { SubpagePanel(accent) {
                        StoryEmptyState(Icons.Outlined.BookmarkBorder, "还没有记下世界的事实", "已经确定的设定与变化，需要 AI 提供有效记录后才会保存。")
                    } }
                    items(snapshot.facts.entries.toList().reversed(), key = { it.key }) { fact ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(fact.key, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(readable(fact.value), style = MaterialTheme.typography.bodyLarge)
                                if (onEdit != null) TextButton(onClick = { onEdit(StoryUpdate(facts = mapOf(fact.key to fact.value))) },
                                    enabled = !busy) { Text("编辑事实") }
                            }
                        }
                    }
                }
                3 -> {
                    item { SubpagePanel(accent, title = "世界日历") {
                        val calendar = snapshot.calendar
                        Text(calendar?.let { "${it.name} · ${it.date}" } ?: "还没有世界日历", style = MaterialTheme.typography.titleMedium)
                        calendar?.rules?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        if (onEdit != null) {
                            if (calendar == null && onGenerateCalendar != null) Button(onClick = onGenerateCalendar, enabled = !busy) {
                                Text(if (busy) "正在处理…" else "按世界观生成日历")
                            }
                            TextButton(onClick = { onEdit(StoryUpdate(calendar = calendar ?: StoryCalendar("", ""))) },
                                enabled = !busy) { Text(if (calendar == null) "手动设置日历" else "编辑日历") }
                        }
                    } }
                    if (snapshot.chronicles.isEmpty()) item { SubpagePanel(accent) {
                        StoryEmptyState(Icons.Outlined.HistoryEdu, "故事还未落笔", "每轮有效记录中的重要事件，会成为这里的编年史。")
                    } }
                    itemsIndexed(snapshot.chronicles.reversed()) { index, event ->
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                                Text((snapshot.chronicles.size - index).toString(), Modifier.padding(12.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(event.storyDate ?: "剧情日期未记", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(event.text, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
