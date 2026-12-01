package com.aitavern.world.presentation.ui.module

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.engine.worldstate.MistJourney
import com.aitavern.world.domain.model.*

@Composable
internal fun MistJourneyPanel(state: GameplayState, enabled: Boolean, submit: (GameplayCommand) -> Unit,
    onRules: () -> Unit, onChat: () -> Unit, onItem: (String) -> Unit) {
    val goal = MistJourney.goal(state)
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("迷雾旅程 · 第一段", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(goal.title, style = MaterialTheme.typography.headlineMedium)
            Text(goal.detail, style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (state.journey == null) {
        Text("读过规则，就可以开始", style = MaterialTheme.typography.titleLarge)
        Text("原书提供了木屋、探索与图纸的世界设定。下面的数值、固定收获和短剧情是应用补充，可在启用前调整。原20条世界书保持原样。")
        JourneyRulesSummary(MistJourneyRules())
        Text("确认后会启用背包、探索、制作和领地入口；只准备规则，礼包仍由你亲手打开。已有自定义玩法不会覆盖。", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { submit(GameplayCommand("MIST_START", journeyRules = MistJourneyRules())) }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("使用推荐规则开始") }
        OutlinedButton(onClick = onRules, modifier = Modifier.fillMaxWidth()) { Text("先调整入门数值") }
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(state.land?.current.orEmpty(), style = MaterialTheme.typography.titleMedium)
        Text("体力 ${state.stamina}/${state.maxStamina}", style = MaterialTheme.typography.titleMedium)
    }
    val command = goal.command
    val block = if (command?.kind == "EXPLORE") state.routes[command.itemId]?.let { MistJourney.requirements(state, it) } else null
    block?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = { if (command == null) onChat() else submit(command) }, enabled = enabled && block == null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text(goal.label) }
    if (state.stamina != null && state.stamina < state.maxStamina) {
        if (MistJourney.held(state, MistJourney.HERB) > 0) OutlinedButton(onClick = { submit(GameplayCommand("USE", MistJourney.HERB)) }, enabled = enabled,
            modifier = Modifier.fillMaxWidth()) { Text("使用草药恢复体力（持有${MistJourney.held(state, MistJourney.HERB)}）") }
        TextButton(onClick = { submit(GameplayCommand("REST")) }, enabled = enabled) { Text("回木屋休整") }
    }
    if (command != null) OutlinedButton(onClick = onChat, modifier = Modifier.fillMaxWidth()) { Text("回到聊天继续剧情") }
    Text("已经发生的故事", style = MaterialTheme.typography.titleLarge)
    Text("这些是应用改编的本地剧情节点；回到聊天后，模型会收到当前物品、目标和变化。", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.moments.asReversed().forEach { moment ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(moment.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(moment.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    if (MistJourney.held(state, "story:mist_ruins_rubbing") > 0) TextButton(onClick = { onItem("story:mist_ruins_rubbing") }) { Text("查看旧路拓片") }
    Text("启用时的入门规则", style = MaterialTheme.typography.titleMedium)
    JourneyRulesSummary(state.journey)
    Text("具体物品用途、配方和升级费用仍可在各自页面编辑。入门方案不能重复启用，避免重置进度或重复领物资。", style = MaterialTheme.typography.bodySmall)
}

@Composable private fun JourneyRulesSummary(rules: MistJourneyRules) {
    listOf(
        "初始体力及上限 ${rules.stamina}；草药每份恢复 ${rules.herbRestore}",
        "礼包：木材 ${rules.packWood}、石料 ${rules.packStone}、草药 ${rules.packHerb}",
        "木屋外缘：消耗 ${rules.scoutCost} 体力，获得木材 ${rules.scoutWood}、石料 ${rules.scoutStone}；首次另得火把图纸1张",
        "火把：学习图纸后，每份消耗木材 ${rules.torchWood}",
        "木屋升级：木材 ${rules.upgradeWood}、石料 ${rules.upgradeStone}",
        "雾中旧路：需要木屋和火把，消耗 ${rules.deepCost} 体力；铁矿石1、草药1，首次另得旧路拓片1",
        "回木屋休整可恢复体力，具体耗时由后续剧情交代；现实离线时间不会暗中推进保护期"
    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
internal fun JourneyRulesForm(enabled: Boolean, report: (String) -> Unit, submit: (GameplayCommand) -> Unit) {
    val labels = listOf("体力上限", "礼包木材", "礼包石料", "礼包草药", "外缘探索体力消耗", "外缘每次木材", "外缘每次石料",
        "制作火把所需木材", "升级木屋所需木材", "升级木屋所需石料", "旧路探索体力消耗", "草药恢复体力")
    val defaults = listOf(30, 2, 2, 1, 8, 4, 2, 2, 6, 4, 12, 10)
    var draft by rememberSaveable { mutableStateOf(defaults.joinToString(",")) }
    val values = draft.split(",").toMutableList()
    Text("应用补充数值", style = MaterialTheme.typography.headlineSmall)
    Text("可直接采用建议值。调整后会作为本分支的入门规则启用；每项为1～1000。")
    labels.forEachIndexed { index, label ->
        OutlinedTextField(values[index], { value ->
            if (!value.contains(',')) { val next = draft.split(",").toMutableList(); next[index] = value; draft = next.joinToString(",") }
        }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    Button(onClick = {
        try {
            val v = values.map { it.toIntOrNull() ?: error("请填写整数") }
            val rules = MistJourneyRules(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10],v[11])
            MistJourney.validate(rules); submit(GameplayCommand("MIST_START", journeyRules = rules))
        } catch (e: IllegalArgumentException) { report(e.message.orEmpty()) } catch (e: IllegalStateException) { report(e.message.orEmpty()) }
    }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("确认这些规则并开始") }
}
