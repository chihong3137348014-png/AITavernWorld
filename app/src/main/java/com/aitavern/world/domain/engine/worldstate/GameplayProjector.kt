package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.domain.engine.worldstate.StoryProjector.withRelationNotice
import com.aitavern.world.domain.model.*
import kotlinx.serialization.json.*

/** Replays local actions in narrative order. Removing a prerequisite also removes its effects. */
object GameplayProjector {
    private val json = Json { ignoreUnknownKeys = false }

    fun project(messages: List<MessageEntity>, base: List<OwnedItem>): GameplayState {
        var state = GameplayState(items = base)
        for (message in StoryProjector.branchRows(messages)) {
            val metadata = StoryProjector.metadata(message)
            try {
                if (message.role == "ASSISTANT" || message.role == "STORY_EDIT") {
                    var next = state
                    for (element in (metadata["storyUpdates"] as? JsonArray).orEmpty()) {
                        val update = StoryProjector.readUpdate(element, message)
                        next = applyStoryUpdate(next, update, message)
                    }
                    state = next.copy(story = next.story.withRelationNotice(metadata))
                    (metadata["storyNotice"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                        state = state.copy(notices = state.notices + it)
                    }
                } else if (message.role == "USER" && metadata["gameplayCommand"] != null) {
                    require(metadata["gameplayText"]?.jsonPrimitive?.content == message.content) { "行动正文已被编辑" }
                    state = apply(state, json.decodeFromJsonElement(metadata.getValue("gameplayCommand")), message)
                }
            } catch (e: Exception) {
                state = state.copy(notices = state.notices + "一条记录暂未应用：${e.message}")
            }
        }
        // Story memory and inventory must expose the same remaining quantities to the model.
        val remaining = state.story.items.mapValues { (key, stack) ->
            stack.copy(quantity = state.items.find { it.id == "story:$key" }?.quantity ?: 0)
        }
        return state.copy(story = state.story.copy(items = remaining,
            notices = state.story.notices + state.notices,
            facts = state.story.facts + MistJourney.facts(state) + buildMap {
                state.stamina?.let { put("玩法体力", JsonPrimitive("$it/${state.maxStamina}")) }
                state.land?.let { put("当前领地", JsonPrimitive(it.current)) }
                if (state.facilities.isNotEmpty()) put("当前领地设施", JsonArray(state.facilities.values.takeLastFacilities()))
                if (state.log.isNotEmpty()) put("近期已执行的玩法行动", JsonArray(state.log.takeLast(8).map(::JsonPrimitive)))
                if (state.log.isNotEmpty()) put("背包当前剩余", JsonPrimitive(state.items.filter { it.quantity > 0 }.takeLast(30).joinToString { "${it.name} ×${it.quantity}" }))
            }))
    }

    fun applyStoryUpdate(state: GameplayState, update: StoryUpdate, message: MessageEntity): GameplayState {
        var next = state.copy(story = StoryProjector.apply(state.story, update, message.id, message.createdAt, manual = message.role == "STORY_EDIT"))
        for (item in update.items) next = gain(next, item, message)
        update.quests?.let { command ->
            val journal = next.quests.apply(command, message.id)
            for (notice in journal.notices.drop(next.quests.notices.size).filter { it.completed }) {
                for (item in notice.quest.rewards) next = gain(next, item, message)
            }
            next = next.copy(quests = journal)
        }
        return next
    }

    fun apply(state: GameplayState, command: GameplayCommand, message: MessageEntity): GameplayState {
        if (TerritoryActions.requiredModules(command.kind) != null) return TerritoryActions.apply(state, command)
        fun validText(text: String, limit: Int = 200) { require(text.isNotBlank() && text.length <= limit) { "名称或说明无效" } }
        fun validCosts(costs: Map<String, Int>) {
            require(costs.isNotEmpty() && costs.size <= 20 && costs.all { it.key.isNotBlank() && it.value in 1..10000 }) { "至少选择一种材料，数量为1～10000" }
        }
        fun validGain(item: StoryItemGain) {
            require(Regex("[a-z][a-z0-9_-]{0,63}").matches(item.key)) { "物品标识无效" }
            validText(item.name, 80)
            require(item.quantity in 1..10000 && item.description.length <= 2400 && item.category.length <= 40 && item.quality.length <= 40) { "产物数量或说明无效" }
        }
        var next = state
        var effective = command
        fun spend(costs: Map<String, Int>, times: Int = 1) {
            for ((id, amount) in costs) {
                val needed = amount.toLong() * times
                val held = next.items.find { it.id == id }
                require(needed in 1..1_000_000 && (held?.quantity ?: 0) >= needed) { "${held?.name ?: "所需物品"}不足" }
                next = next.copy(items = next.items.map { if (it.id == id) it.copy(quantity = it.quantity - needed.toInt()) else it })
            }
        }
        when (command.kind) {
            "MIST_START" -> next = MistJourney.start(state, command.journeyRules ?: MistJourneyRules())
            "ITEM_RULE" -> {
                val rule = requireNotNull(command.useRule)
                require(state.items.any { it.id == rule.itemId && it.quantity > 0 }) { "只能设置持有物品" }
                require(rule.mode in listOf("CONSUME", "OPEN", "LEARN") && rule.stamina in 0..10000) { "使用方式或恢复量无效" }
                validText(rule.effect, 600)
                require(rule.contents.size <= 20) { "礼包内容最多20项" }
                rule.contents.forEach(::validGain)
                if (rule.mode == "OPEN") require(rule.contents.isNotEmpty()) { "原书未写明礼包内容，请先填写后再开启" }
                if (rule.mode == "LEARN") require(state.recipes[rule.recipeId]?.blueprintId == rule.itemId) { "请先建立绑定这件图纸的配方" }
                next = state.copy(rules = state.rules + (rule.itemId to rule))
            }
            "USE_STORY" -> {
                require(command.quantity in 1..999) { "使用数量须为1～999" }
                val item = state.items.find { it.id == command.itemId } ?: error("物品已不在背包")
                spend(mapOf(command.itemId to 1), command.quantity)
                next = next.copy(log = next.log + "使用了【${item.name}】×${command.quantity}\n物品简述：${item.description.ifBlank { "未提供" }.take(600)}")
            }
            // Persisted legacy actions must retain their already-settled effects on replay.
            "USE" -> {
                require(command.quantity in 1..999) { "使用数量须为1～999" }
                val item = state.items.find { it.id == command.itemId } ?: error("物品已不在背包")
                val rule = state.rules[command.itemId] ?: error("请先设置物品用途")
                if (rule.mode == "LEARN") {
                    require(command.quantity == 1 && rule.recipeId !in state.learned) { "此配方已学会，或使用数量不是1" }
                    require(state.recipes.containsKey(rule.recipeId)) { "配方已不存在" }
                }
                if (rule.stamina > 0) {
                    require(state.stamina != null) { "请先设置体力" }
                    require(state.stamina < state.maxStamina) { "体力已满，没有消耗物品" }
                }
                spend(mapOf(command.itemId to 1), command.quantity)
                next = next.copy(stamina = state.stamina?.let { (it.toLong() + rule.stamina.toLong() * command.quantity).coerceAtMost(state.maxStamina.toLong()).toInt() },
                    learned = if (rule.mode == "LEARN") state.learned + rule.recipeId else state.learned)
                if (rule.mode == "OPEN") for (reward in rule.contents) {
                    val total = reward.quantity.toLong() * command.quantity
                    require(total <= 10000) { "单次产物超过10000，请减少使用数量" }
                    next = gain(next, reward.copy(quantity = total.toInt()), message)
                }
                next = next.copy(log = next.log + "使用 ${item.name} ×${command.quantity}：${rule.effect}；物品简述：${item.description.ifBlank { "未提供" }.take(600)}")
            }
            "RECIPE" -> {
                val recipe = requireNotNull(command.recipe)
                require(Regex("[a-z][a-z0-9_-]{0,63}").matches(recipe.id)) { "配方标识无效" }
                validText(recipe.name, 80); validCosts(recipe.costs); validGain(recipe.output)
                require(recipe.costs.keys.all { id -> state.items.any { it.id == id } }) { "请选择背包中已知的材料" }
                val sameBlueprint = state.recipes[recipe.id]?.blueprintId == recipe.blueprintId
                require(recipe.blueprintId.isBlank() || sameBlueprint || state.items.any { it.id == recipe.blueprintId && it.quantity > 0 }) { "请持有对应图纸后再设置" }
                // A consumed blueprint must not prevent editing an already learned recipe.
                next = state.copy(recipes = state.recipes + (recipe.id to recipe),
                    learned = if (sameBlueprint) state.learned else state.learned - recipe.id)
            }
            "CRAFT" -> {
                require(command.quantity in 1..999) { "制作数量须为1～999" }
                val recipe = state.recipes[command.itemId] ?: error("配方不存在")
                require(recipe.blueprintId.isBlank() || recipe.id in state.learned) { "请先使用对应图纸学习此配方" }
                spend(recipe.costs, command.quantity)
                val total = recipe.output.quantity.toLong() * command.quantity
                require(total <= 10000) { "单次产物过多" }
                next = gain(next, recipe.output.copy(quantity = total.toInt()), message)
                next = next.copy(log = next.log + "制作 ${recipe.name} ×${command.quantity}，获得 ${recipe.output.name} ×$total")
            }
            "STAMINA" -> {
                require(command.maxStamina in 1..10000 && command.stamina in 0..command.maxStamina) { "体力须在0～上限之间，上限不超过10000" }
                next = state.copy(stamina = command.stamina, maxStamina = command.maxStamina)
            }
            "REST" -> {
                require(state.journey != null && state.land != null && state.stamina != null) { "需要先启用迷雾旅程并拥有木屋" }
                require(state.stamina < state.maxStamina) { "体力已经恢复，无需再次休整" }
                next = state.copy(stamina = state.maxStamina, log = state.log + "回木屋休整，体力恢复到${state.maxStamina}。具体耗时由后续剧情交代。")
            }
            "EXPEDITION_RULE" -> {
                val rule = requireNotNull(command.expedition)
                validText(rule.name, 80)
                require(rule.staminaCost in 1..10000 && rule.rewards.size in 1..20) { "探索需消耗体力，并填写1～20项已确认的奖励" }
                require(rule.id.isBlank() || Regex("[a-z][a-z0-9_-]{0,63}").matches(rule.id)) { "路线标识无效" }
                require(rule.requiredLand.length <= 80 && rule.firstRewards.size <= 20 && rule.requiredItems.size <= 20 && rule.requiredItems.values.all { it in 1..10000 }) { "路线条件无效" }
                (rule.rewards + rule.firstRewards).forEach(::validGain)
                next = state.copy(expedition = rule, routes = if (rule.id.isBlank()) state.routes else state.routes + (rule.id to rule))
            }
            "EXPLORE" -> {
                val rule = if (command.itemId.isNotBlank()) state.routes[command.itemId] ?: error("探索路线不存在") else state.expedition ?: error("请先设置探索路线")
                val stamina = state.stamina ?: error("请先设置体力")
                MistJourney.requirements(state, rule)?.let { error(it) }
                val routeId = rule.id.ifBlank { "custom" }
                val rewards = rule.rewards + if (routeId !in state.explored) rule.firstRewards else emptyList()
                next = state.copy(stamina = stamina - rule.staminaCost, explored = state.explored + routeId)
                for (reward in rewards) next = gain(next, reward, message)
                effective = command.copy(itemId = rule.id)
                next = next.copy(log = next.log + "探索 ${rule.name}；体力 -${rule.staminaCost}；获得 ${rewards.joinToString { "${it.name} ×${it.quantity}" }}")
            }
            "LAND_PLAN" -> {
                val plan = requireNotNull(command.land)
                validText(plan.current, 80); validText(plan.target, 80); validCosts(plan.costs)
                require(plan.current != plan.target) { "升级前后名称应不同" }
                require(plan.costs.keys.all { id -> state.items.any { it.id == id } }) { "请选择已知材料" }
                next = state.copy(land = plan)
            }
            "UPGRADE" -> {
                val plan = state.land ?: error("请先设置领地升级方案")
                require(plan.costs.isNotEmpty()) { "本次升级已完成，请设置下一级方案" }
                spend(plan.costs)
                next = next.copy(land = plan.copy(current = plan.target, target = "", costs = emptyMap()),
                    log = next.log + "领地从 ${plan.current} 升级为 ${plan.target}")
            }
            else -> error("不支持的玩法操作")
        }
        return MistJourney.remember(state, next, effective, message.id)
    }

    private fun Collection<Facility>.takeLastFacilities() = toList().takeLast(24).map { facility ->
        JsonPrimitive("${facility.placement.name} · ${facility.placement.location} · " +
            "${facility.type} · ${facility.level}级 · ${facility.status}" +
            facility.effect.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty())
    }

    private fun gain(state: GameplayState, item: StoryItemGain, message: MessageEntity): GameplayState {
        val id = "story:${item.key}"
        val old = state.items.find { it.id == id }
        require(old == null || old.name == item.name && (old.quality.isBlank() || item.quality.isBlank() || old.quality == item.quality)
            && (old.category.isBlank() || item.category.isBlank() || old.category == item.category)) { "物品标识对应了其他物品" }
        val total = (old?.quantity ?: 0).toLong() + item.quantity
        require(total <= 1_000_000) { "物品数量超出限制" }
        val origin = ItemOrigin(message.id, 0, item.quantity, message.createdAt, message.content.take(360))
        val owned = OwnedItem(id, item.name, item.description.ifBlank { old?.description.orEmpty() }, total.toInt(),
            item.category.ifBlank { old?.category.orEmpty() }, item.quality.ifBlank { old?.quality.orEmpty() }, old?.origins.orEmpty() + origin, fromStory = true)
        val storyOld = state.story.items[item.key]
        val stack = StoryItemStack(item.key, owned.name, owned.description, owned.quantity, owned.category, owned.quality,
            // Assistant updates already recorded their origin via StoryProjector.apply.
            if (message.role == "ASSISTANT") storyOld?.origins.orEmpty() else storyOld?.origins.orEmpty() + StoryItemOrigin(message.id, item.quantity, message.createdAt))
        return state.copy(items = state.items.filterNot { it.id == id } + owned, story = state.story.copy(items = state.story.items + (item.key to stack)))
    }
}
