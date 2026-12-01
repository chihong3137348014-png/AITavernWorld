package com.aitavern.world.domain.model

import com.aitavern.world.data.entity.WorldModuleEntity
import kotlinx.serialization.Serializable

@Serializable
data class QuestUpdate(val publish: List<StoryQuest> = emptyList(), val finish: List<String> = emptyList())

@Serializable
data class StoryQuest(
    val key: String, val title: String, val objective: String, val announcement: String,
    val rewards: List<StoryItemGain> = emptyList(),
)

data class QuestNotice(val messageId: String, val quest: StoryQuest, val completed: Boolean)

data class QuestJournal(
    val active: Map<String, StoryQuest> = emptyMap(),
    val completed: Set<String> = emptySet(),
    val notices: List<QuestNotice> = emptyList(),
) {
    fun apply(update: QuestUpdate, message: String): QuestJournal {
        require(update.publish.size <= 4 && update.finish.size <= 8) { "本轮任务变化过多" }
        require(update.finish.distinct().size == update.finish.size) { "同一个任务不能重复领奖" }
        val finished = update.finish.mapNotNull { key ->
            if (key in completed) null else active[key] ?: error("正在进行的任务中没有「$key」")
        }
        val open = (active - update.finish.toSet()).toMutableMap()
        val publish = mutableListOf<StoryQuest>()
        for (quest in update.publish) {
            val key = quest.key
            require(keyPattern.matches(key)) { "任务编号格式无效" }
            require(quest.title.isNotBlank() && quest.title.length <= 100 &&
                quest.objective.isNotBlank() && quest.objective.length <= 1200 &&
                quest.announcement.isNotBlank() && quest.announcement.length <= 2000) { "任务名称、目标或发布剧情无效" }
            require(quest.rewards.size <= 8 && quest.rewards.map { it.key }.distinct().size == quest.rewards.size &&
                quest.rewards.all { keyPattern.matches(it.key) && it.name.isNotBlank() && it.name.length <= 80 &&
                    it.quantity in 1..10_000 && it.description.length <= 2400 && it.quality.length <= 40 &&
                    it.category.length <= 40 }) { "任务奖励物品无效" }
            when {
                key in completed || key in update.finish -> continue
                open[key] == quest -> continue
                key in open -> error("任务编号已用于另一个任务")
            }
            open[key] = quest
            publish += quest
        }
        require(open.size <= 40) { "进行中的任务过多" }
        return QuestJournal(open, completed + finished.map { it.key },
            notices + finished.map { QuestNotice(message, it, true) } + publish.map { QuestNotice(message, it, false) })
    }

    fun prompt(): String = """
        [当前存档的任务]
        仅当剧情有明确委托时才发布任务。把委托人实际说的话与发布场景写入 announcement，由应用单独显示，正文不重复发布。
        在 [[WORLD_UPDATE]] 的 JSON 中可加 "quests":{"publish":[{"key":"stable_key","title":"名称","objective":"可核对的完成条件","announcement":"发布时的剧情","rewards":[{"key":"item_key","name":"奖励物品","quantity":1}]}],"finish":["已满足条件的现有任务编号"]}。
        依据本轮剧情和现有状态判定完成。未完成的任务继续保持原编号。完成时只填 finish，应用会发出通知并把已约定奖励放入背包。不要在 items 中重复登记任务奖励。
        正在进行：${active.values.joinToString("\n") { "${it.key}｜${it.title}｜${it.objective}" }.take(8000).ifBlank { "暂无" }}
    """.trimIndent()

    companion object {
        const val MODULE_ID = "module_quests"
        private val keyPattern = Regex("[a-z][a-z0-9_-]{0,63}")
        fun enabled(modules: List<WorldModuleEntity>) = modules.any { it.isEnabled && it.moduleId == MODULE_ID }
    }
}
