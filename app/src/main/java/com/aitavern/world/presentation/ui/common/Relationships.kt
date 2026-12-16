package com.aitavern.world.presentation.ui.common

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.*
import java.util.UUID

private fun signed(number: Int) = if (number > 0) "+$number" else number.toString()

/** One small, expandable receipt per scene. No draft, navigation or send callback. */
@Composable
internal fun RelationshipScene(groups: List<RelationshipGroup>, modifier: Modifier = Modifier) {
    if (groups.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    var expanded by remember(groups) { mutableStateOf(false) }
    val ambiguous = remember(groups) {
        groups.groupBy { it.personName }.filterValues { rows -> rows.map { it.personKey }.distinct().size > 1 }.keys
    }
    Surface(onClick = { expanded = !expanded }, modifier = modifier.fillMaxWidth(),
        color = colors.surface, contentColor = colors.onSurface, shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .8f))) {
        Column(Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.Relationship, null, Modifier.size(19.dp), tint = colors.primary)
                Spacer(Modifier.width(7.dp))
                Text("本幕关系", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = colors.primary)
                if (!expanded && groups.size > 3) Text("共 ${groups.size} 项", style = MaterialTheme.typography.labelMedium)
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "收起关系明细" else "展开关系明细", Modifier.size(22.dp), tint = colors.onSurfaceVariant)
            }
            (if (expanded) groups else groups.take(3)).forEach { group ->
                val name = if (group.personName in ambiguous) "${group.personName}（${group.personKey}）" else group.personName
                RelationshipLine("$name · ${group.label}", group.before, group.after)
                if (expanded) {
                    group.changes.forEachIndexed { index, change ->
                        val reason = change.reason.ifBlank { "未记录缘由" }
                        Text("${index + 1}   ${change.before} → ${change.after}   $reason",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RelationshipLine(title: String, before: Int, after: Int) {
    val colors = MaterialTheme.colorScheme
    val delta = after - before
    // Signed values and arrows are neutral: higher vigilance is not automatically beneficial.
    val values: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("$before → $after", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Surface(color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
                Text(signed(delta), Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 275.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.18f ||
            title.length > 14 || before.toString().length + after.toString().length > 8) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                values()
            }
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            values()
        }
    }
}

internal data class RelationshipDraft(val personKey: String, val rule: RelationshipRule? = null, val adjust: Boolean = false)

/** Shared between the world character tab, story memory and the optional NPC inspector. */
@Composable
internal fun RelationshipProfile(book: RelationshipBook, personKey: String, busy: Boolean = false,
    edit: ((RelationshipDraft) -> Unit)? = null) {
    val rules = remember(book.rules, personKey, edit != null) { book.forPerson(personKey).filter { it.enabled || edit != null } }
    if (rules.isEmpty() && edit == null) return
    val colors = MaterialTheme.colorScheme
    val history = remember(book.receipts, personKey) {
        book.receipts.values.filter { it.change.personKey == personKey }.asReversed()
    }
    var visible by remember(personKey) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (rules.isNotEmpty()) {
            Divider(color = colors.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.Relationship, null, Modifier.size(18.dp), tint = colors.primary)
                Text("与你的关系", Modifier.padding(start = 7.dp).weight(1f), style = MaterialTheme.typography.labelLarge)
                if (history.isNotEmpty()) TextButton(onClick = { visible = if (visible == 0) 5 else 0 }) {
                    Text(if (visible == 0) "明细 · ${history.size}" else "收起明细")
                }
            }
        }
        rules.forEach { rule ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rule.label + if (rule.enabled) "" else " · 停用", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${rule.value}", fontWeight = FontWeight.SemiBold, color = colors.onSurface,
                        style = MaterialTheme.typography.titleMedium)
                }
                LinearProgressIndicator(progress = (rule.value - rule.min).toFloat() / (rule.max - rule.min),
                    modifier = Modifier.fillMaxWidth(), color = if (rule.enabled) colors.primary else colors.outline,
                    trackColor = colors.surfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${rule.min} ～ ${rule.max}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant)
                    if (edit != null) {
                        if (rule.enabled) TextButton(enabled = !busy, onClick = { edit(RelationshipDraft(personKey, rule, true)) }) { Text("记变化") }
                        IconButton(enabled = !busy, onClick = { edit(RelationshipDraft(personKey, rule)) }) {
                            Icon(Icons.Outlined.Tune, "设置${rule.label}", tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (visible > 0) {
            history.take(visible).forEach { item ->
                val change = item.change
                val status = if (book.rules[change.key]?.enabled == false) "（已停用）" else ""
                Text("${if (item.manual) "手动" else "剧情"} · ${item.label}$status   ${change.before} → ${change.after}（${signed(change.delta)}）" +
                    change.reason.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (visible < history.size) TextButton(onClick = { visible += 10 }) { Text("更早的记录") }
        }
        if (edit != null && rules.size < 16) TextButton(enabled = !busy, onClick = { edit(RelationshipDraft(personKey)) }) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Text(if (rules.isEmpty()) "设置关系" else "添加关系指标")
        }
    }
}

private val suggestedMetrics = linkedMapOf("affection" to "好感度", "trust" to "信任", "loyalty" to "忠诚",
    "guard" to "戒备", "reputation" to "声望")

@Composable
internal fun RelationshipEditor(draft: RelationshipDraft, story: StorySnapshot, busy: Boolean, error: String?,
    onClose: () -> Unit, onSave: (StoryUpdate) -> Unit) {
    val person = story.people[draft.personKey]
    val old = draft.rule
    val adjust = draft.adjust && old != null
    val metricChoices = suggestedMetrics.filterKeys { story.relations.current(draft.personKey, it) == null }
    val custom = remember(draft) { "custom-" + UUID.randomUUID() }
    val eventId = remember(draft) { UUID.randomUUID().toString() }
    var metric by remember(draft) { mutableStateOf(old?.metric ?: metricChoices.keys.firstOrNull() ?: custom) }
    var label by remember(draft) { mutableStateOf(old?.label ?: metricChoices[metric].orEmpty()) }
    var min by remember(draft) { mutableStateOf(old?.min?.toString().orEmpty()) }
    var max by remember(draft) { mutableStateOf(old?.max?.toString().orEmpty()) }
    var current by remember(draft) { mutableStateOf(if (adjust) "" else old?.value?.toString().orEmpty()) }
    var enabled by remember(draft) { mutableStateOf(old?.enabled ?: true) }
    var reason by remember(draft) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val candidate = if (min.toIntOrNull() != null && max.toIntOrNull() != null && current.toIntOrNull() != null)
        RelationshipRule(draft.personKey, metric, label.trim(), min.toInt(), max.toInt(), current.toInt(), enabled) else null
    val problem = when {
        person == null -> "该人物已不在当前分支。"
        old != null && old != story.relations.rules[old.key] -> "资料已变化，请关闭后重新打开。"
        candidate == null -> "请输入完整的整数数值。"
        adjust && candidate.value !in candidate.min..candidate.max -> "请输入范围内的数值。"
        adjust && candidate.value == old?.value -> "新数值与原值相同。"
        adjust -> null
        else -> runCatching { story.relations.configure(candidate, story.people) }.exceptionOrNull()?.message
    }
    AlertDialog(onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (adjust) "记录${old?.label}变化" else "设置关系") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val identity = if (story.people.values.count { it.name == person?.name } > 1) "（${draft.personKey}）" else ""
                Text("${person?.name.orEmpty()}$identity · 当前世界 / 当前分支", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                if (!adjust) {
                    if (old == null) Box {
                        OutlinedButton(enabled = !busy, onClick = { menu = true }) {
                            Text(metricChoices[metric] ?: "自定义指标")
                            Icon(Icons.Outlined.ExpandMore, null)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            (metricChoices + (custom to "自定义指标")).forEach { (id, name) ->
                                DropdownMenuItem(text = { Text(name) }, onClick = {
                                    menu = false; metric = id; label = metricChoices[id].orEmpty()
                                })
                            }
                        }
                    }
                    OutlinedTextField(label, { label = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("指标名称") }, enabled = !busy)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(min, { min = it.take(8) }, Modifier.weight(1f), singleLine = true,
                            label = { Text("下限") }, enabled = !busy)
                        OutlinedTextField(max, { max = it.take(8) }, Modifier.weight(1f), singleLine = true,
                            label = { Text("上限") }, enabled = !busy)
                    }
                    if (old == null) Row {
                        TextButton(enabled = !busy, onClick = { min = "0"; max = "100" }) { Text("0 ～ 100") }
                        TextButton(enabled = !busy, onClick = { min = "-100"; max = "100" }) { Text("−100 ～ 100") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (enabled) "已启用" else "暂停结算", Modifier.weight(1f))
                        Switch(enabled, { enabled = it }, enabled = !busy)
                    }
                }
                if (old != null) Text("当前 ${old.value}  ·  范围 ${old.min} ～ ${old.max}")
                if (adjust || old == null) {
                    OutlinedTextField(current, { current = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(if (adjust) "变化后的值" else "初始值") }, enabled = !busy)
                }
                if (adjust) {
                    if (problem == null && candidate != null) RelationshipLine(label, old!!.value, candidate.value)
                    OutlinedTextField(reason, { reason = it.take(160) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("缘由（可选）") }, enabled = !busy)
                } else Text("从下一幕起，按正式剧情记录结算。旧剧情不补算。", style = MaterialTheme.typography.bodySmall)
                val warning = error ?: problem?.takeIf { current.isNotBlank() || person == null }
                if (warning != null) Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = candidate != null && problem == null && !busy, onClick = {
            if (candidate != null && problem == null) {
                onSave(if (adjust) StoryUpdate(relationships = listOf(RelationshipChange(eventId,
                    draft.personKey, metric, old!!.value, candidate.value, reason.trim())))
                else StoryUpdate(relationshipRule = candidate))
            }
        }) { Text(if (busy) "保存中…" else "保存") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("取消") } })
}
