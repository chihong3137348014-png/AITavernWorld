package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.domain.model.*

internal object TerritoryActions {
    fun requiredModules(kind: String): Set<String>? = when (kind) {
        "FACILITY_BLUEPRINT" -> setOf("CRAFTING")
        "BUILD_FACILITY" -> setOf("CRAFTING", "TERRITORY")
        "REGISTER_FACILITY", "UPGRADE_FACILITY", "FINISH_FACILITY" -> setOf("TERRITORY")
        else -> null
    }

    fun apply(state: GameplayState, command: GameplayCommand): GameplayState {
        fun validate(rule: ConstructionRule) {
            require(rule.effect.isNotBlank() && rule.effect.length <= 300) { "请填写设施效果（最多300字）" }
            require(rule.completionCondition.length <= 160) { "剧情完工条件最多160字" }
            require(rule.costs.size in 1..20 && rule.costs.all { (id, count) ->
                count in 1..10000 && state.items.any { it.id == id }
            }) { "请选择1～20种已知材料，每种用量为1～10000" }
        }

        if (command.kind == "FACILITY_BLUEPRINT") {
            val blueprint = requireNotNull(command.facilityBlueprint)
            require(blueprint.facilityType.isNotBlank() && blueprint.facilityType.length <= 80) { "请填写设施类型（最多80字）" }
            require(blueprint.itemId in state.blueprints || MistJourney.held(state, blueprint.itemId) > 0) { "需要先获得这张图纸" }
            require(blueprint.itemId !in blueprint.rule.costs) { "图纸不能作为自身的建造材料" }
            require(blueprint.rule.costs.keys.none { it in state.blueprints }) { "已登记的设施图纸不能作为材料消耗" }
            validate(blueprint.rule)
            return state.copy(blueprints = state.blueprints + (blueprint.itemId to blueprint))
        }

        val building = command.kind == "BUILD_FACILITY"
        val registering = command.kind == "REGISTER_FACILITY"
        val facility = if (building || registering) {
            val placement = requireNotNull(command.placement)
            require(placement.id.isNotBlank() && placement.id.length <= 80 && placement.id !in state.facilities) { "设施编号无效或已使用" }
            require(listOf(placement.name, placement.location).all { it.isNotBlank() && it.length <= 80 }) { "请填写设施名称和位置（各最多80字）" }
            require(state.facilities.values.none { it.placement.name == placement.name && it.placement.location == placement.location }) {
                "这个位置已有同名设施，请换一个名称"
            }
            val blueprint = if (building) {
                val saved = state.blueprints[command.itemId] ?: error("请先登记并解锁这张设施图纸")
                require(saved == command.facilityBlueprint) { "图纸规则已改变，请重新打开建造页面" }
                saved
            } else {
                val effect = requireNotNull(command.construction).effect
                require(effect.length <= 300 && command.quantity in 1..1000) { "设施说明最多300字，等级为1～1000" }
                val existing = Facility(placement, placement.name, command.quantity, effect)
                return state.copy(facilities = state.facilities + (placement.id to existing))
            }
            Facility(placement, blueprint.facilityType, 0, "")
        } else state.facilities[command.itemId] ?: error("此设施不在当前存档")

        val name = "【${facility.placement.name}】（${facility.placement.location}）"
        val change = when (command.kind) {
            "FINISH_FACILITY" -> {
                val pending = facility.pending ?: error("此设施没有待完成工程")
                require(command.quantity == facility.level + 1 && command.construction == pending) { "工程已变更，请重新查看" }
                val finished = facility.copy(level = facility.level + 1, effect = pending.effect, pending = null)
                return state.copy(facilities = state.facilities + (facility.placement.id to finished),
                    log = state.log + "$name 已按剧情完工，达到 ${finished.level} 级，效果：${finished.effect}")
            }
            "UPGRADE_FACILITY" -> {
                require(facility.pending == null) { "请先完成当前工程" }
                require(command.quantity == facility.level && facility.level in 1..999) { "设施等级已改变或已达上限" }
                requireNotNull(command.construction)
            }
            "BUILD_FACILITY" -> requireNotNull(command.facilityBlueprint).rule
            else -> error("不支持的领地操作")
        }
        validate(change)
        require(change.costs.keys.none { it in state.blueprints }) { "已登记的设施图纸不能作为材料消耗" }
        require(MistJourney.enough(state, change.costs)) { "背包材料不足" }
        val nextLevel = facility.level + 1
        val updated = if (change.completionCondition.isBlank()) facility.copy(level = nextLevel, effect = change.effect)
            else facility.copy(pending = change)
        val progress = if (updated.pending == null) "已完成，达到 $nextLevel 级，效果：${change.effect}"
            else "${updated.status}，目标 $nextLevel 级，完工条件：${change.completionCondition}，完工效果：${change.effect}"
        val materials = state.items.filter { it.id in change.costs }.joinToString("、") {
            "${it.name} ×${change.costs.getValue(it.id)}"
        }
        val spent = state.items.map { item -> item.copy(quantity = item.quantity - (change.costs[item.id] ?: 0)) }
        return state.copy(items = spent, facilities = state.facilities + (facility.placement.id to updated),
            log = state.log + "${if (building) "建造" else "升级"} $name，$progress。已消耗材料：$materials")
    }
}
