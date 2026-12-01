package com.aitavern.world.presentation.ui.world

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.PersonGenerationField
import com.aitavern.world.domain.model.PersonGenerationPlan
import com.aitavern.world.domain.model.PersonGenerationSettings
import com.aitavern.world.presentation.ui.common.TideTonalField
import com.aitavern.world.presentation.ui.common.tidePrimaryButtonColors
import com.aitavern.world.presentation.ui.common.tideTonalButtonColors
import java.util.UUID

@Composable
internal fun PersonGenerationPicker(
    settings: PersonGenerationSettings,
    busy: Boolean,
    error: String?,
    loadError: String?,
    onClose: (() -> Unit)? = null,
    onGenerate: (Set<String>) -> Unit,
    onUpdate: ((PersonGenerationSettings) -> PersonGenerationSettings, (String?) -> Unit) -> Unit,
    forWorkshop: Boolean = false,
    initialSelection: Set<String> = PersonGenerationSettings.defaultFieldIds,
    canGenerate: Boolean = true,
) {
    val availableFields = if (forWorkshop) settings.availableWorkshopFields else settings.availableFields
    val availableIds = availableFields.map { it.id }.toSet()
    val availablePlans = settings.plans.filter { availableIds.containsAll(it.fieldIds) }
    var selected by remember { mutableStateOf(initialSelection.intersect(availableIds)) }
    var activePlanId by remember { mutableStateOf<String?>(null) }
    var plansExpanded by remember { mutableStateOf(false) }
    var showProfileFields by remember { mutableStateOf(initialSelection.any { it.startsWith(PersonGenerationSettings.PROFILE_PREFIX) }) }
    var editingField by remember { mutableStateOf<PersonGenerationField?>(null) }
    var namingPlan by remember { mutableStateOf(false) }
    var deletingField by remember { mutableStateOf<PersonGenerationField?>(null) }
    var deletingPlan by remember { mutableStateOf<PersonGenerationPlan?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val activePlan = availablePlans.find { it.id == activePlanId }
    val enabled = !busy && !saving
    val canEdit = enabled && loadError == null

    fun update(change: (PersonGenerationSettings) -> PersonGenerationSettings, onSaved: () -> Unit = {}) {
        saving = true
        saveError = null
        onUpdate(change) { failure ->
            saving = false
            saveError = failure
            if (failure == null) onSaved()
        }
    }

    val fields: @Composable () -> Unit = {
        Text(if (forWorkshop) "勾选要生成的内容。已有姓名和未勾选的草稿内容会保留。"
            else "姓名必填。勾选本次要让 AI 生成的内容，生成后可以再编辑。")
        Box {
            FilledTonalButton(colors = tideTonalButtonColors(), onClick = { plansExpanded = true }, enabled = enabled && availablePlans.isNotEmpty()) {
                Text(activePlan?.name ?: "套用方案")
            }
            DropdownMenu(expanded = plansExpanded, onDismissRequest = { plansExpanded = false }) {
                availablePlans.forEach { plan ->
                    DropdownMenuItem(text = { Text(plan.name) }, onClick = {
                        selected = plan.fieldIds
                        showProfileFields = selected.any { it.startsWith(PersonGenerationSettings.PROFILE_PREFIX) }
                        activePlanId = plan.id
                        plansExpanded = false
                    })
                }
            }
        }
        val visibleFields = if (showProfileFields) availableFields else availableFields.filterNot {
            it.id.startsWith(PersonGenerationSettings.PROFILE_PREFIX)
        }
        visibleFields.forEach { field ->
            val checked = field.id in selected
            val custom = field in settings.fields
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox,
                    onValueChange = { selected = if (it) selected + field.id else selected - field.id }),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(8.dp))
                    Text(field.label, Modifier.weight(1f))
                }
                if (custom) TextButton(enabled = canEdit, onClick = { saveError = null; editingField = field }) { Text("编辑") }
            }
        }
        TextButton(enabled = canEdit && settings.fields.size < 20, onClick = {
            saveError = null
            editingField = PersonGenerationField(UUID.randomUUID().toString(), "")
        }) { Text("添加自定义条目") }
        if (forWorkshop) TextButton(onClick = { showProfileFields = !showProfileFields }, enabled = enabled) {
            val count = selected.count { it.startsWith(PersonGenerationSettings.PROFILE_PREFIX) }
            Text(if (showProfileFields) "收起角色卡档案条目 · 已选 $count" else "更多角色卡档案条目 · 已选 $count")
        }
        Divider()
        TextButton(enabled = canEdit && settings.plans.size < 20, onClick = { saveError = null; namingPlan = true }) {
            Text("将所选条目存为方案")
        }
        activePlan?.let { plan ->
            Row {
                TextButton(enabled = canEdit && plan.fieldIds != selected, onClick = {
                    val ids = selected
                    update({ current -> current.copy(plans = current.plans.map {
                        if (it.id == plan.id) it.copy(fieldIds = ids) else it
                    }) })
                }) { Text("更新方案") }
                TextButton(enabled = canEdit, onClick = { deletingPlan = plan }) { Text("删除方案") }
            }
        }
        (error ?: loadError ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    val generate: @Composable () -> Unit = {
        Button(colors = tidePrimaryButtonColors(), enabled = enabled && canGenerate, onClick = { onGenerate(selected) }) {
            Text(if (busy) "正在生成…" else "开始生成")
        }
    }
    if (onClose == null) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("选择生成条目", style = MaterialTheme.typography.titleMedium)
                fields()
                generate()
            }
        }
    } else {
        AlertDialog(onDismissRequest = { if (enabled) onClose() },
            title = { Text("选择生成人物的条目") },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) { fields() }
            },
            confirmButton = generate,
            dismissButton = { TextButton(enabled = enabled, onClick = onClose) { Text("取消") } })
    }

    editingField?.let { field ->
        var label by remember(field.id) { mutableStateOf(field.label) }
        var instruction by remember(field.id) { mutableStateOf(field.instruction) }
        val isNew = settings.fields.none { it.id == field.id }
        fun close() { editingField = null; saveError = null }
        AlertDialog(onDismissRequest = { if (!saving) close() }, title = { Text(if (isNew) "添加自定义条目" else "编辑自定义条目") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TideTonalField(label, { label = it.take(40) }, label = { Text("条目名称") }, singleLine = true, enabled = !saving)
                TideTonalField(instruction, { instruction = it.take(400) }, label = { Text("生成要求（可选）") },
                    minLines = 2, maxLines = 4, enabled = !saving)
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!isNew) TextButton(enabled = !saving, onClick = { close(); deletingField = field }) { Text("删除条目") }
            } },
            confirmButton = { TextButton(enabled = !saving && label.isNotBlank(), onClick = {
                val entry = field.copy(label = label.trim(), instruction = instruction.trim())
                update({ current -> current.copy(fields = if (isNew) current.fields + entry
                    else current.fields.map { if (it.id == entry.id) entry else it }) }) {
                    if (isNew) selected += field.id
                    close()
                }
            }) { Text("保存条目") } },
            dismissButton = { TextButton(enabled = !saving, onClick = ::close) { Text("取消") } })
    }
    if (namingPlan) {
        var name by remember { mutableStateOf("") }
        fun close() { namingPlan = false; saveError = null }
        AlertDialog(onDismissRequest = { if (!saving) close() }, title = { Text("保存人物生成方案") },
            text = { Column {
                TideTonalField(name, { name = it.take(40) }, label = { Text("方案名称") }, singleLine = true, enabled = !saving)
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !saving && name.isNotBlank(), onClick = {
                val plan = PersonGenerationPlan(UUID.randomUUID().toString(), name.trim(), selected)
                update({ it.copy(plans = it.plans + plan) }) { activePlanId = plan.id; close() }
            }) { Text("保存方案") } },
            dismissButton = { TextButton(enabled = !saving, onClick = ::close) { Text("取消") } })
    }
    val fieldToDelete = deletingField
    val planToDelete = deletingPlan
    if (fieldToDelete != null || planToDelete != null) {
        fun close() { deletingField = null; deletingPlan = null; saveError = null }
        AlertDialog(onDismissRequest = { if (!saving) close() },
            title = { Text(if (fieldToDelete != null) "删除「${fieldToDelete.label}」？" else "删除「${planToDelete?.name}」？") },
            text = { Column {
                if (fieldToDelete != null) Text("该条目会从生成方案里移除，已经保存的人物仍保留这项资料。")
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !saving, onClick = {
                update({ current ->
                    if (fieldToDelete != null) current.removeField(fieldToDelete.id)
                    else current.copy(plans = current.plans.filterNot { it.id == planToDelete?.id })
                }) {
                    if (fieldToDelete != null) selected -= fieldToDelete.id
                    if (planToDelete != null) activePlanId = null
                    close()
                }
            }) { Text("删除") } },
            dismissButton = { TextButton(enabled = !saving, onClick = ::close) { Text("取消") } })
    }
}
