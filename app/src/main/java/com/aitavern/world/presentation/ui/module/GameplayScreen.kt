package com.aitavern.world.presentation.ui.module

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aitavern.world.domain.model.*
import com.aitavern.world.domain.engine.worldstate.MistJourney
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.viewmodel.GameplayViewModel
import java.util.UUID

/** Each action has its own page; item uses hand the saved action to the chat for narration. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameplayScreen(onBack: () -> Unit, onOpen: (String, String, String?) -> Unit,
    onItem: (String, String?) -> Unit, onChat: (String?) -> Unit = {},
    onUseSaved: (String, String) -> Unit = { _, _ -> }, model: GameplayViewModel = hiltViewModel()) {
    val inventory by model.state.collectAsState()
    val busy by model.busy.collectAsState()
    val error by model.error.collectAsState()
    val done by model.done.collectAsState()
    val state = inventory.gameplay
    val scroll = rememberScrollState()
    val journeyGoal = if (model.kind == "JOURNEY" && model.mode.isBlank()) MistJourney.goal(state).title else ""
    LaunchedEffect(journeyGoal) { if (journeyGoal.isNotBlank()) scroll.animateScrollTo(0) }
    LaunchedEffect(error) { if (error != null && model.mode.startsWith("facility-")) scroll.animateScrollTo(0) }
    val title = when (model.mode) {
        "item-rule" -> "物品用途"
        "use" -> "使用物品"
        "recipe" -> "配方规则"
        "expedition" -> "探索规则"
        "land" -> "领地规则"
        "facility-blueprint" -> "登记设施图纸"
        "facility-build" -> "按图纸建造"
        "facility-register" -> "登记已有设施"
        "facility-upgrade" -> "升级设施"
        "stamina" -> "体力设置"
        "journey-rules" -> "入门规则"
        else -> when (model.kind) { "JOURNEY" -> "迷雾旅程"; "TERRITORY" -> "领地"; "CRAFTING" -> "图纸与制作"; else -> "探索" }
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(done) { if (done) {
        val used = model.usedMessageId
        if (used != null && model.usedBranchId != null) {
            model.consumeDone(); onUseSaved(model.usedBranchId!!, used)
        } else if (model.mode.isNotBlank()) onBack() else { model.consumeDone(); snackbar.showSnackbar("行动已完成，背包和记录已保存") }
    } }
    Scaffold(topBar = { SubpageToolbar(accent = TideAccent.APRICOT, title = { Text(title) }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, "返回") }
    }) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxWidth().verticalScroll(scroll).imePadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(inventory.branchName.ifBlank { "当前故事分支" }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (model.mode.isNotBlank() && model.mode != "use" && !model.mode.startsWith("facility-")) Text("应用补充规则 · 由你确认后生效，不改动原世界书。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                inventory.readError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (inventory.branchId == null) Text("正在读取故事；没有主线时请先进入聊天。")
                else when (model.mode) {
                    "item-rule" -> ItemRuleForm(state, model.itemId, !busy, model::report, model::submit)
                    "use" -> UseItemForm(state, model.itemId, !busy, model::report, model::submit)
                    "recipe" -> RecipeForm(state, model.itemId, !busy, model::report, model::submit)
                    "expedition" -> ExpeditionForm(state, !busy, model::report, model::submit)
                    "land" -> LandForm(state, !busy, model::report, model::submit)
                    "facility-blueprint", "facility-build", "facility-register", "facility-upgrade" ->
                        FacilityForm(state, model.mode, model.itemId, !busy, model::report, model::submit)
                    "stamina" -> StaminaForm(state, !busy, model::report, model::submit)
                    "journey-rules" -> JourneyRulesForm(!busy, model::report, model::submit)
                    else -> {
                        when (model.kind) {
                            "JOURNEY" -> MistJourneyPanel(state, !busy, model::submit,
                                onRules = { onOpen("journey-rules", "", inventory.branchId) },
                                onChat = { onChat(inventory.branchId) }, onItem = { onItem(it, inventory.branchId) })
                            "TERRITORY" -> {
                                Text("${state.facilities.size} 座设施", style = MaterialTheme.typography.bodyLarge)
                                FacilityList(state, !busy, { onOpen("facility-upgrade", it, inventory.branchId) }, model::submit)
                                OutlinedButton(onClick = { onOpen("facility-register", "", inventory.branchId) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("登记剧情中已有的设施")
                                }
                                val plan = state.land
                                Text("领地整体", style = MaterialTheme.typography.titleMedium)
                                plan?.let { Text(it.current) }
                                if (plan != null && plan.costs.isNotEmpty()) {
                                    Text("下一阶段 · ${plan.target}", style = MaterialTheme.typography.titleLarge)
                                    CostSummary(plan.costs, state)
                                    ActionButton("确认升级", !busy) { model.submit(GameplayCommand("UPGRADE")) }
                                } else Text(if (plan == null) "还没有登记领地整体等级。" else "可以设置下一阶段的整体升级方案。")
                                OutlinedButton(onClick = { onOpen("land", "", inventory.branchId) }, modifier = Modifier.fillMaxWidth()) { Text("设置升级方案") }
                            }
                            "CRAFTING" -> {
                                BlueprintList(state, !busy) { mode, id -> onOpen(mode, id, inventory.branchId) }
                                Text("物品制作", style = MaterialTheme.typography.titleLarge)
                                OutlinedButton(onClick = { onOpen("recipe", "", inventory.branchId) }, modifier = Modifier.fillMaxWidth()) { Text("添加配方") }
                                if (state.recipes.isEmpty()) Text("还没有配方。按世界书或剧情中已确认的材料与产物建立规则；高级配方可以绑定图纸。")
                                state.recipes.values.forEach { recipe ->
                                    OutlinedCard(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(recipe.name, style = MaterialTheme.typography.titleLarge)
                                            Text(if (recipe.blueprintId.isBlank()) "基础配方" else if (recipe.id in state.learned) "图纸已学会" else "需要先使用图纸学习",
                                                color = MaterialTheme.colorScheme.primary)
                                            CostSummary(recipe.costs, state)
                                            Text("获得 ${recipe.output.name} ×${recipe.output.quantity}")
                                            TextButton(onClick = { onOpen("recipe", recipe.id, inventory.branchId) }) { Text("编辑配方") }
                                            ActionButton("制作一份", !busy && (recipe.blueprintId.isBlank() || recipe.id in state.learned)) {
                                                model.submit(GameplayCommand("CRAFT", itemId = recipe.id))
                                            }
                                            if (recipe.blueprintId.isNotBlank() && recipe.id !in state.learned) TextButton(onClick = { onItem(recipe.blueprintId, inventory.branchId) }) { Text("查看图纸") }
                                        }
                                    }
                                }
                            }
                            else -> {
                                Text(state.expedition?.name ?: "探索路线尚未设置", style = MaterialTheme.typography.bodyLarge)
                                Text("体力 ${state.stamina?.toString() ?: "未设置"} / ${state.maxStamina}", style = MaterialTheme.typography.titleLarge)
                                OutlinedButton(onClick = { onOpen("stamina", "", inventory.branchId) }) { Text("设置体力") }
                                (if (state.routes.isEmpty()) listOfNotNull(state.expedition) else state.routes.values.toList()).forEach { rule ->
                                    Text(rule.name, style = MaterialTheme.typography.titleMedium)
                                    Text("消耗 ${rule.staminaCost} 体力")
                                    Text("固定收获：${rule.rewards.joinToString { "${it.name} ×${it.quantity}" }}")
                                    if (rule.firstRewards.isNotEmpty()) Text(if (rule.id in state.explored) "首次收获已领取" else "首次另得：${rule.firstRewards.joinToString { "${it.name} ×${it.quantity}" }}")
                                    if (rule.requiredLand.isNotBlank()) Text("领地要求：${rule.requiredLand}或更高阶段")
                                    if (rule.requiredItems.isNotEmpty()) Text("需要携带：${rule.requiredItems.entries.joinToString { (id, quantity) -> "${state.items.find { it.id == id }?.name ?: if (id == MistJourney.TORCH) "火把" else id} ×$quantity" }}（不会扣除）")
                                    val block = MistJourney.requirements(state, rule)
                                    block?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                    ActionButton(if (rule.id.isBlank()) "确认探索一次" else "探索${rule.name}", !busy && block == null) { model.submit(GameplayCommand("EXPLORE", rule.id)) }
                                }
                                if (state.journey != null && state.stamina != null && state.stamina < state.maxStamina) TextButton(onClick = { model.submit(GameplayCommand("REST")) }, enabled = !busy) { Text("回木屋休整") }
                                OutlinedButton(onClick = { onOpen("expedition", "", inventory.branchId) }, modifier = Modifier.fillMaxWidth()) { Text("设置探索路线") }
                            }
                        }
                        if (model.kind != "JOURNEY") {
                        Text("最近行动", style = MaterialTheme.typography.titleMedium)
                        if (state.log.isEmpty()) Text("还没有执行记录。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.log.takeLast(8).asReversed().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text("玩法操作会写入当前分支，回到聊天可继续故事；删除相关行动会重新计算后续结果。商店购入的原始库存由世界共享，各分支分别记录使用。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                state.notices.lastOrNull()?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable private fun ActionButton(label: String, enabled: Boolean, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(label) }
}
@Composable private fun Field(label: String, value: String, number: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text))
}
private fun integer(text: String, label: String) = text.toIntOrNull() ?: error("$label 需要填写整数")
private fun attempt(report: (String) -> Unit, block: () -> Unit) { try { block() } catch (e: IllegalArgumentException) { report(e.message ?: "请检查输入") } catch (e: IllegalStateException) { report(e.message ?: "请检查输入") } }

@Composable private fun ChooseItem(label: String, items: List<OwnedItem>, selected: String, optional: Boolean = false, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label：${items.find { it.id == selected }?.name ?: if (optional) "无" else "请选择"}")
        }
        DropdownMenu(expanded, { expanded = false }) {
            if (optional) DropdownMenuItem(text = { Text("无") }, onClick = { change(""); expanded = false })
            items.filter { it.quantity > 0 }.forEach { item -> DropdownMenuItem(text = { Text("${item.name} ×${item.quantity}") }, onClick = { change(item.id); expanded = false }) }
        }
    }
}

@Composable private fun CostFields(state: GameplayState, values: Map<String, String>, change: (String, String) -> Unit) {
    Text("材料费用", style = MaterialTheme.typography.titleMedium)
    Text("只填写需要消耗的材料；留空或0表示不用。", style = MaterialTheme.typography.bodySmall)
    if (state.items.none { it.quantity > 0 }) Text("背包没有材料，先在剧情中获得物品或从商店购买。")
    state.items.filter { it.quantity > 0 || values.containsKey(it.id) }.forEach { item -> Field("${item.name}（持有${item.quantity}）", values[item.id].orEmpty(), true) { change(item.id, it) } }
}
private fun costs(values: Map<String, String>) = values.filterValues { it.isNotBlank() }.mapValues { integer(it.value, "材料数量") }.filterValues { it != 0 }
@Composable private fun CostSummary(costs: Map<String, Int>, state: GameplayState) {
    costs.forEach { (id, quantity) ->
        val item = state.items.find { it.id == id }
        Text("${item?.name ?: "来源已失效的材料"} · 需要 $quantity / 持有 ${item?.quantity ?: 0}",
            color = if ((item?.quantity ?: 0) >= quantity) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
    }
}

@Composable private fun BlueprintList(state: GameplayState, enabled: Boolean, open: (String, String) -> Unit) {
    Text("设施图纸", style = MaterialTheme.typography.titleLarge)
    Text("从剧情或商店获得图纸后，在这里登记。每次建造只扣材料，建好的设施可在领地查看。")
    OutlinedButton(onClick = { open("facility-blueprint", "") }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("登记设施图纸")
    }
    if (state.blueprints.isEmpty()) Text("还没有解锁的设施图纸。")
    state.blueprints.values.forEach { blueprint ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(blueprint.facilityType, style = MaterialTheme.typography.titleMedium)
                Text(state.items.find { it.id == blueprint.itemId }?.name ?: "已登记图纸")
                Text(blueprint.rule.effect)
                Text(blueprint.rule.completionCondition.ifBlank { "立即完工" })
                CostSummary(blueprint.rule.costs, state)
                ActionButton("建造一座", enabled) { open("facility-build", blueprint.itemId) }
                TextButton(onClick = { open("facility-blueprint", blueprint.itemId) }, enabled = enabled) { Text("修改建造规则") }
            }
        }
    }
}

@Composable private fun FacilityList(state: GameplayState, enabled: Boolean,
    upgrade: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    var finishing by rememberSaveable { mutableStateOf<String?>(null) }
    if (state.facilities.isEmpty()) Text("还没有设施。可登记剧情中已有的设施，或从「图纸与制作」建造。")
    state.facilities.values.forEach { facility ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val placement = facility.placement
                Text(placement.name, style = MaterialTheme.typography.titleLarge)
                Text("${placement.location} · ${facility.type}")
                Text("${if (facility.level == 0) "尚未投用" else "${facility.level} 级"} · ${facility.status}")
                if (facility.effect.isNotBlank()) Text(facility.effect)
                val pending = facility.pending
                if (pending == null) {
                    ActionButton("设置并确认升级", enabled && facility.level < 1000) { upgrade(placement.id) }
                } else {
                    Text("目标 ${facility.level + 1} 级 · ${pending.effect}")
                    Text("剧情完工条件 · ${pending.completionCondition}")
                    ActionButton("标记剧情已完工", enabled) { finishing = placement.id }
                }
            }
        }
    }
    val facility = finishing?.let(state.facilities::get)
    val pending = facility?.pending
    if (facility != null && pending != null) AlertDialog(onDismissRequest = { finishing = null },
        title = { Text("确认${facility.placement.name}已完工") },
        text = { Text("剧情已满足「${pending.completionCondition}」后，确认达到 ${facility.level + 1} 级。") },
        confirmButton = { TextButton(enabled = enabled, onClick = {
            finishing = null
            submit(GameplayCommand("FINISH_FACILITY", facility.placement.id, facility.level + 1, construction = pending))
        }) { Text("确认完工") } },
        dismissButton = { TextButton(onClick = { finishing = null }) { Text("返回") } })
}

@Composable private fun FacilityForm(state: GameplayState, mode: String, id: String, enabled: Boolean,
    report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    val blueprint = state.blueprints[id]
    val facility = state.facilities[id]
    val defining = mode == "facility-blueprint"
    val building = mode == "facility-build"
    val registering = mode == "facility-register"
    val missingBlueprint = (building || defining && id.isNotBlank()) && blueprint == null
    if (missingBlueprint || (mode == "facility-upgrade" && facility == null)) {
        Text("这条记录已不在当前存档。")
        return
    }
    var itemId by rememberSaveable { mutableStateOf(id) }
    var name by rememberSaveable { mutableStateOf(blueprint?.facilityType.orEmpty()) }
    var location by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("1") }
    var effect by rememberSaveable { mutableStateOf(blueprint?.rule?.effect.orEmpty()) }
    var condition by rememberSaveable { mutableStateOf(blueprint?.rule?.completionCondition.orEmpty()) }
    var amounts by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.mapSaver(
        save = { it }, restore = { saved -> saved.mapValues { it.value as String } }
    )) { mutableStateOf(blueprint?.rule?.costs.orEmpty().mapValues { it.value.toString() }) }
    val placementId = rememberSaveable { UUID.randomUUID().toString() }
    if (defining) {
        if (blueprint == null) {
            val items = state.items.filter { it.id !in state.blueprints && it.quantity > 0 }
            ChooseItem("背包中的图纸", items, itemId) { selected ->
                itemId = selected
                amounts = amounts - selected
            }
            if (items.isEmpty()) Text("先从剧情或商店获得设施图纸。")
        } else Text(state.items.find { it.id == id }?.name ?: "已解锁图纸")
        Field("可建造的设施类型", name) { name = it }
    } else if (building || registering) {
        if (building) Text("设施类型 · ${blueprint?.facilityType}")
        Field("这座设施的名称", name) { name = it }
        Field("设施位置", location) { location = it }
        if (registering) Field("当前等级", level, true) { level = it }
    } else if (facility != null) {
        Text("${facility.placement.name} · ${facility.placement.location}")
        Text("${facility.level} 级 → ${facility.level + 1} 级")
    }
    if (building && blueprint != null) {
        Text("完工效果 · ${blueprint.rule.effect}")
        Text(blueprint.rule.completionCondition.ifBlank { "立即完工" })
        CostSummary(blueprint.rule.costs, state)
    } else {
        Field(when { defining -> "建成后的效果"; registering -> "现有效果（可选）"; else -> "升级后的效果" }, effect) { effect = it }
        if (!registering) {
            Field("剧情完工条件（留空立即完工）", condition) { condition = it }
            val eligible = state.items.filter { it.id !in state.blueprints && (!defining || it.id != itemId) }
            CostFields(state.copy(items = eligible), amounts) { key, value -> amounts = amounts + (key to value) }
        }
    }
    val label = when { defining -> "保存设施图纸"; building -> "确认扣料建造"; registering -> "保存设施"; else -> "确认扣料升级" }
    ActionButton(label, enabled && (!defining || itemId.isNotBlank())) { attempt(report) {
        val rule = ConstructionRule(effect.trim(), if (building || registering) emptyMap() else costs(amounts), condition.trim())
        submit(when {
            defining -> GameplayCommand("FACILITY_BLUEPRINT", facilityBlueprint = FacilityBlueprint(itemId, name.trim(), rule))
            building && blueprint != null -> GameplayCommand("BUILD_FACILITY", id, facilityBlueprint = blueprint,
                placement = FacilityPlacement(placementId, name.trim(), location.trim()))
            registering -> GameplayCommand("REGISTER_FACILITY", quantity = integer(level, "当前等级"), construction = rule,
                placement = FacilityPlacement(placementId, name.trim(), location.trim()))
            facility != null -> GameplayCommand("UPGRADE_FACILITY", id, facility.level, construction = rule)
            else -> error("记录已不存在")
        })
    } }
}

@Composable private fun StaminaForm(state: GameplayState, enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    var current by rememberSaveable { mutableStateOf(state.stamina?.toString().orEmpty()) }
    var maximum by rememberSaveable { mutableStateOf(state.maxStamina.toString()) }
    Text("原书没有初始体力数值。这里的100只是应用可编辑上限，保存后才成为当前分支的规则。")
    Field("当前体力", current, true) { current = it }; Field("体力上限", maximum, true) { maximum = it }
    ActionButton("保存体力", enabled) { attempt(report) { submit(GameplayCommand("STAMINA", stamina = integer(current, "当前体力"), maxStamina = integer(maximum, "体力上限"))) } }
}

@Composable private fun LandForm(state: GameplayState, enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    var current by rememberSaveable { mutableStateOf(state.land?.current.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(state.land?.target.orEmpty()) }
    var amounts by remember { mutableStateOf(state.land?.costs.orEmpty().mapValues { it.value.toString() }) }
    Text("迷雾原书的成长顺序：破旧木屋 → 木屋 → 石屋 → 庄园 → 城堡 → 要塞 → 王城 → 圣城 → 神城。具体费用由你补充。")
    Field("当前领地", current) { current = it }; Field("升级目标", target) { target = it }
    CostFields(state, amounts) { id, value -> amounts = amounts + (id to value) }
    ActionButton("保存升级方案", enabled) { attempt(report) { submit(GameplayCommand("LAND_PLAN", land = LandPlan(current, target, costs(amounts)))) } }
}

@Composable private fun ExpeditionForm(state: GameplayState, enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    var name by rememberSaveable { mutableStateOf(state.expedition?.name.orEmpty()) }
    var stamina by rememberSaveable { mutableStateOf(state.expedition?.staminaCost?.toString().orEmpty()) }
    val old = state.expedition?.rewards?.firstOrNull()
    var outputId by rememberSaveable { mutableStateOf(old?.let { reward -> state.items.find { it.id == "story:${reward.key}" }?.id }.orEmpty()) }
    var outputName by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(old?.quantity?.toString() ?: "1") }
    val key = rememberSaveable { old?.key ?: "gather_${UUID.randomUUID().toString().replace("-", "")}" }
    Text("先设定一条固定收获的路线。随机事件、战斗与掉落概率仍由剧情处理。")
    Field("路线名称", name) { name = it }; Field("每次消耗体力", stamina, true) { stamina = it }
    ChooseItem("收获已有物品", state.items.filter { it.fromStory }, outputId, true) { outputId = it }
    if (outputId.isBlank()) Field("新物品名称", outputName) { outputName = it }
    Field("每次收获数量", amount, true) { amount = it }
    state.expedition?.rewards?.drop(1)?.takeIf { it.isNotEmpty() }?.let { rest -> Text("其余收获保留：${rest.joinToString { "${it.name} ×${it.quantity}" }}") }
    if (state.expedition?.firstRewards?.isNotEmpty() == true) Text("首次奖励和携带条件保持这条路线的现有规则。", style = MaterialTheme.typography.bodySmall)
    ActionButton("保存探索路线", enabled) { attempt(report) {
        val existing = state.items.find { it.id == outputId }
        require(existing == null || existing.fromStory) { "世界旧库存暂不能作为探索产物，请填写一个新物品名称" }
        val rewards = listOf(StoryItemGain(existing?.id?.removePrefix("story:") ?: key, existing?.name ?: outputName, integer(amount, "收获数量"),
            existing?.description ?: old?.description.orEmpty(), existing?.category ?: old?.category.orEmpty(), existing?.quality ?: old?.quality.orEmpty())) + state.expedition?.rewards.orEmpty().drop(1)
        submit(GameplayCommand("EXPEDITION_RULE", expedition = state.expedition?.copy(name = name, staminaCost = integer(stamina, "消耗体力"), rewards = rewards)
            ?: ExpeditionRule(name, integer(stamina, "消耗体力"), rewards)))
    } }
}

@Composable private fun RecipeForm(state: GameplayState, recipeId: String, enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    val old = state.recipes[recipeId]
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }; var outputName by rememberSaveable { mutableStateOf(old?.output?.name.orEmpty()) }
    var outputDescription by rememberSaveable { mutableStateOf(old?.output?.description.orEmpty()) }; var quantity by rememberSaveable { mutableStateOf(old?.output?.quantity?.toString() ?: "1") }
    var blueprint by rememberSaveable { mutableStateOf(old?.blueprintId.orEmpty()) }; var amounts by remember { mutableStateOf(old?.costs.orEmpty().mapValues { it.value.toString() }) }
    val id = rememberSaveable { old?.id ?: "recipe_${UUID.randomUUID().toString().replace("-", "")}" }
    Field("配方名称", name) { name = it }
    ChooseItem("需要学习的图纸", state.items, blueprint, true) { blueprint = it }
    Text("绑定图纸后，到该物品的用途页选择“学习图纸”并选择此配方。基础配方可不绑定。", style = MaterialTheme.typography.bodySmall)
    if (old != null) Text("保留同一张图纸时，编辑配方会保留已学会状态；更换图纸后需要重新学习。", style = MaterialTheme.typography.bodySmall)
    CostFields(state, amounts) { item, value -> amounts = amounts + (item to value) }
    Field("成品名称", outputName) { outputName = it }; Field("成品说明", outputDescription) { outputDescription = it }
    Field("每份产出数量", quantity, true) { quantity = it }
    ActionButton("保存配方", enabled) { attempt(report) { submit(GameplayCommand("RECIPE", recipe = CraftRecipe(id, name, costs(amounts),
        StoryItemGain(old?.output?.key ?: "made_${id.removePrefix("recipe_")}", outputName, integer(quantity, "成品数量"), outputDescription), blueprint))) } }
}

@Composable private fun ItemRuleForm(state: GameplayState, itemId: String, enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    val item = state.items.find { it.id == itemId }
    if (item == null) { Text("物品已不在当前背包。"); return }
    val old = state.rules[itemId]
    var mode by rememberSaveable { mutableStateOf(old?.mode ?: "CONSUME") }
    var effect by rememberSaveable { mutableStateOf(old?.effect.orEmpty()) }
    var stamina by rememberSaveable { mutableStateOf(old?.stamina?.toString() ?: "0") }
    var recipeId by rememberSaveable { mutableStateOf(old?.recipeId.orEmpty()) }
    var lootName by rememberSaveable { mutableStateOf(old?.contents?.firstOrNull()?.name.orEmpty()) }
    var lootAmount by rememberSaveable { mutableStateOf(old?.contents?.firstOrNull()?.quantity?.toString() ?: "1") }
    val lootKey = rememberSaveable { old?.contents?.firstOrNull()?.key ?: "pack_${UUID.randomUUID().toString().replace("-", "")}" }
    val extraContents = old?.contents.orEmpty().drop(1)
    var extraAmounts by remember { mutableStateOf(extraContents.associate { it.key to it.quantity.toString() }) }
    Text(item.name, style = MaterialTheme.typography.headlineSmall)
    listOf("CONSUME" to "消耗使用", "OPEN" to "开启礼包", "LEARN" to "学习图纸").forEach { (value, label) ->
        Row(Modifier.fillMaxWidth().selectable(mode == value, role = Role.RadioButton, onClick = { mode = value }), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(mode == value, null); Text(label)
        }
    }
    Field("使用后发生什么", effect) { effect = it }
    if (mode == "CONSUME") Field("每件恢复体力（不用则填0）", stamina, true) { stamina = it }
    if (mode == "OPEN") {
        Text("原世界书没有写明新手礼包的内容。这里填写的是你补充的固定奖励。")
        Field("礼包产物名称", lootName) { lootName = it }; Field("每个礼包产出数量", lootAmount, true) { lootAmount = it }
        extraContents.forEach { reward -> Field("${reward.name}数量", extraAmounts[reward.key].orEmpty(), true) { extraAmounts = extraAmounts + (reward.key to it) } }
    }
    if (mode == "LEARN") {
        Text("选择要学习的配方", style = MaterialTheme.typography.titleMedium)
        state.recipes.values.filter { it.blueprintId == itemId }.forEach { recipe ->
            Row(Modifier.fillMaxWidth().selectable(recipe.id == recipeId, role = Role.RadioButton, onClick = { recipeId = recipe.id }), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(recipe.id == recipeId, null); Text(recipe.name)
            }
        }
        if (state.recipes.values.none { it.blueprintId == itemId }) Text("请先到“图纸与制作”添加配方，并把这件物品选为所需图纸。")
    }
    ActionButton("保存物品用途", enabled) { attempt(report) {
        submit(GameplayCommand("ITEM_RULE", useRule = ItemUseRule(itemId, mode, effect,
            if (mode == "CONSUME") integer(stamina, "恢复体力") else 0, if (mode == "LEARN") recipeId else "",
            if (mode == "OPEN") listOf((old?.contents?.firstOrNull() ?: StoryItemGain(lootKey, lootName, 1)).copy(name = lootName, quantity = integer(lootAmount, "产出数量"))) +
                extraContents.map { it.copy(quantity = integer(extraAmounts[it.key].orEmpty(), "${it.name}数量")) } else emptyList())))
    } }
}

@Composable private fun UseItemForm(state: GameplayState, itemId: String, enabled: Boolean, report: (String) -> Unit,
    submit: (GameplayCommand) -> Unit) {
    val item = state.items.find { it.id == itemId }
    if (item == null) { Text("物品已不在背包。"); return }
    var amount by rememberSaveable { mutableStateOf("1") }
    Text("${item.name} · 持有 ${item.quantity} 件", style = MaterialTheme.typography.bodyLarge)
    Text(item.description.ifBlank { "这件物品暂时没有简述，Ason 将结合世界设定和当前剧情描写。" })
    Text("确认后回到聊天，使用效果与可能获得的道具由 Ason 决定。", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Field("使用数量", amount, true) { amount = it }
    ActionButton("确认使用并继续剧情", enabled && item.quantity > 0) {
        attempt(report) { submit(GameplayCommand("USE_STORY", itemId, integer(amount, "使用数量"))) }
    }
}
