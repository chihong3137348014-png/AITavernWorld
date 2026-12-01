package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.domain.model.*
import kotlinx.serialization.json.*

/** Rebuild from accepted visible messages; deletion/edit/fork cannot leave a stale global NPC cache. */
object StoryProjector {
    private val json = Json { ignoreUnknownKeys = false }
    private val keyPattern = Regex("[a-z][a-z0-9_-]{0,63}")
    fun apply(snapshot: StorySnapshot, update: StoryUpdate, messageId: String, timestamp: Long): StorySnapshot {
        require(update.version == 1) { "不支持此剧情记录版本" }
        require(update.npcs.size <= 20 && update.locations.size <= 12 && update.facts.size <= 30 && update.events.size <= 12) { "一轮剧情变化过多" }
        require(update.items.size <= 20 && update.items.map { it.key }.distinct().size == update.items.size) { "本轮物品超过20项或标识重复" }
        require(update.npcs.map { it.key }.distinct().size == update.npcs.size && update.locations.map { it.key }.distinct().size == update.locations.size) { "同一批变化中的人物或地点标识重复" }
        fun key(value: String) { require(keyPattern.matches(value)) { "人物/地点/物品标识须为稳定的英文小写标识" } }
        fun field(value: String?, limit: Int) { require(value == null || value.length <= limit) { "剧情记录字段过长" } }
        val places = snapshot.locations.toMutableMap()
        for (place in update.locations) {
            key(place.key); field(place.name, 80); field(place.description, 2400)
            val old = places[place.key]
            val name = place.name ?: old?.name
            require(!name.isNullOrBlank()) { "新地点必须有名称" }
            places.remove(place.key)
            val parent = (place.parentKey ?: old?.parentKey)?.takeIf { it.isNotBlank() }
            places[place.key] = StoryLocation(place.key, name, place.description ?: old?.description.orEmpty(), parent)
        }
        for (place in update.locations) {
            val visited = mutableSetOf(place.key)
            var parent = places.getValue(place.key).parentKey
            while (parent != null) {
                val ancestor = places[parent] ?: error("地点引用了未知的上一级地点")
                require(visited.add(parent)) { "地点不能包含自己或自己的上级" }
                parent = ancestor.parentKey
            }
        }
        val people = snapshot.people.toMutableMap()
        for (person in update.npcs) {
            key(person.key); field(person.name, 80); field(person.description, 2400); field(person.personality, 1200)
            require(person.state.toString().length <= 4000) { "人物状态过长" }
            val old = people[person.key]
            val name = person.name ?: old?.name
            require(!name.isNullOrBlank()) { "新人物必须有名称" }
            val location = person.locationKey ?: old?.locationKey
            require(location.isNullOrBlank() || places.containsKey(location)) { "人物引用了未知地点" }
            val details = old?.details.orEmpty() + person.details
            require(details.size <= 20 && details.all { (label, value) -> label.isNotBlank() && label.length <= 40 && value.length <= 1200 }) {
                "人物自定义条目最多 20 项，名称最多 40 字，单项内容最多 1200 字"
            }
            people.remove(person.key)
            people[person.key] = StoryPerson(person.key, name, person.description ?: old?.description.orEmpty(),
                person.personality ?: old?.personality.orEmpty(), location?.takeIf { it.isNotBlank() },
                JsonObject(old?.state.orEmpty() + person.state), details)
        }
        for ((name, value) in update.facts) {
            require(name.isNotBlank() && name.length <= 100 && value.toString().length <= 2400) { "世界事实名称或内容无效" }
        }
        require(update.events.all { it.isNotBlank() && it.length <= 600 }) { "事件摘要必须为非空短文本" }
        val facts = snapshot.facts.toMutableMap()
        update.facts.forEach { (name, value) -> facts.remove(name); facts[name] = value }
        val items = snapshot.items.toMutableMap()
        for (gain in update.items) {
            key(gain.key); field(gain.name, 80); field(gain.description, 2400); field(gain.category, 40); field(gain.quality, 40)
            require(gain.name.isNotBlank() && gain.quantity in 1..10000) { "获得物品须有名称，数量须为1～10000的整数" }
            val old = items[gain.key]
            require(old == null || old.name == gain.name && (gain.quality.isBlank() || old.quality.isBlank() || gain.quality == old.quality)
                && (gain.category.isBlank() || old.category.isBlank() || gain.category == old.category)) { "同一物品标识引用了不同名称、品质或类别，请使用不同key" }
            val quantity = (old?.quantity ?: 0).toLong() + gain.quantity
            require(quantity <= 1_000_000) { "物品累计数量超出限制" }
            items[gain.key] = StoryItemStack(gain.key, gain.name, gain.description.ifBlank { old?.description.orEmpty() }, quantity.toInt(),
                gain.category.ifBlank { old?.category.orEmpty() }, gain.quality.ifBlank { old?.quality.orEmpty() },
                old?.origins.orEmpty() + StoryItemOrigin(messageId, gain.quantity, timestamp))
        }
        val calendar = update.calendar?.let {
            require(it.name.isNotBlank() && it.name.length <= 80 && it.date.isNotBlank() && it.date.length <= 120 &&
                it.rules.orEmpty().length <= 1200) { "世界日历的名称、日期或说明无效" }
            it.copy(rules = it.rules ?: snapshot.calendar?.takeIf { previous -> previous.name == it.name }?.rules)
        } ?: snapshot.calendar
        return snapshot.copy(people = people, locations = places, facts = facts,
            chronicles = snapshot.chronicles + update.events.map { StoryChronicle(messageId, it, timestamp, calendar?.date) },
            items = items, calendar = calendar)
    }

    fun metadata(message: MessageEntity): JsonObject = message.metadata?.let {
        runCatching { Json.parseToJsonElement(it) as JsonObject }.getOrNull()
    } ?: JsonObject(emptyMap())

    fun project(messages: List<MessageEntity>): StorySnapshot {
        var snapshot = StorySnapshot()
        for (message in messages.filter { !it.isDeleted && (it.role == "ASSISTANT" || it.role == "STORY_EDIT") }) {
            val metadata = metadata(message)
            val notice = (metadata["storyNotice"] as? JsonPrimitive)?.contentOrNull
            try {
                var next = snapshot
                for (element in (metadata["storyUpdates"] as? JsonArray).orEmpty()) {
                    next = apply(next, json.decodeFromJsonElement<StoryUpdate>(element), message.id, message.createdAt)
                }
                snapshot = next
                if (!notice.isNullOrBlank()) snapshot = snapshot.copy(notices = snapshot.notices + notice)
            } catch (_: Exception) {
                snapshot = snapshot.copy(notices = snapshot.notices + "一条剧情变化因编辑、删除或引用缺失而暂未应用。")
            }
        }
        return snapshot
    }

    fun prompt(snapshot: StorySnapshot, query: String = ""): String = buildString {
        if (snapshot.people.isEmpty() && snapshot.locations.isEmpty() && snapshot.facts.isEmpty() && snapshot.chronicles.isEmpty() &&
            snapshot.items.isEmpty() && snapshot.calendar == null) return@buildString
        appendLine("[当前分支已保存的剧情记忆数据；选择与输入关联及近期记录，未列出不代表不存在。沿用稳定 key 更新，不要重建同一人物。]")
        snapshot.calendar?.let { appendLine("世界日历 ${it.name}，当前日期 ${it.date} ${it.rules.orEmpty()}") }
        fun excerpt(value: String?, limit: Int): String = value.orEmpty().let { if (it.length > limit) it.take(limit) + "…（略）" else it }
        fun section(lines: List<String>, quota: Int) {
            var used = 0
            for (line in lines) if (used + line.length + 1 <= quota && length + line.length + 1 <= 16000) {
                appendLine(line); used += line.length + 1
            }
        }
        val relevantPeople = snapshot.people.values.filter { !it.name.isNullOrBlank() && query.contains(it.name!!, ignoreCase = true) }
        val people = (relevantPeople + snapshot.people.values.toList().asReversed()).distinctBy { it.key }.take(20)
        val relevantPlaces = snapshot.locations.values.filter { place ->
            (!place.name.isNullOrBlank() && query.contains(place.name!!, ignoreCase = true)) || people.any { it.locationKey == place.key }
        }
        val places = (relevantPlaces + snapshot.locations.values.toList().asReversed()).distinctBy { it.key }.take(12)
        val facts = (snapshot.facts.entries.filter { query.contains(it.key, ignoreCase = true) } + snapshot.facts.entries.toList().asReversed()).distinctBy { it.key }.take(25)
        section(snapshot.items.values.toList().asReversed().take(30).map {
            "当前剩余物品 ${it.key}: ${it.name} ×${it.quantity}；类别 ${it.category}；品质 ${it.quality}；${excerpt(it.description, 120)}"
        }, 3000)
        section(facts.map { "事实 ${it.key}: ${excerpt(it.value.toString(), 350)}" }, 4000)
        section(places.map { "地点 ${it.key}: ${it.name} — ${excerpt(it.description, 150)}；上级 ${it.parentKey.orEmpty()}" }, 2500)
        section(people.map {
            val details = it.details.entries.filter { entry -> entry.value.isNotBlank() }
                .joinToString("；") { (label, value) -> "$label ${excerpt(value, 80)}" }
            "人物 ${it.key}: ${it.name} — ${excerpt(it.description, 150)}；性格 ${excerpt(it.personality, 100)}；地点 ${it.locationKey.orEmpty()}；状态 ${excerpt(it.state.toString(), 250)}" +
                if (details.isEmpty()) "" else "；自定义条目 ${excerpt(details, 260)}"
        }, 7000)
        section(snapshot.chronicles.takeLast(8).map { "已发生（${it.storyDate ?: "日期未记"}）：${excerpt(it.text, 180)}" }, 1800)
    }
}
