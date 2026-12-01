package com.aitavern.world.domain.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** User-confirmed native rules, separate from imported lore. All numbers are explicit. */
@Serializable
data class ItemUseRule(val itemId: String, val mode: String = "CONSUME", val effect: String = "",
    val stamina: Int = 0, val recipeId: String = "", val contents: List<StoryItemGain> = emptyList())

@Serializable
data class CraftRecipe(val id: String, val name: String, val costs: Map<String, Int>, val output: StoryItemGain,
    val blueprintId: String = "")

@Serializable
data class ExpeditionRule(val name: String, val staminaCost: Int, val rewards: List<StoryItemGain>,
    val id: String = "", val requiredItems: Map<String, Int> = emptyMap(), val requiredLand: String = "",
    val firstRewards: List<StoryItemGain> = emptyList())

@Serializable
data class LandPlan(val current: String, val target: String, val costs: Map<String, Int>)

@Serializable
data class ConstructionRule(val effect: String, val costs: Map<String, Int>, val completionCondition: String = "")

@Serializable
data class FacilityBlueprint(val itemId: String, val facilityType: String, val rule: ConstructionRule)

@Serializable
data class FacilityPlacement(val id: String, val name: String, val location: String)

data class Facility(val placement: FacilityPlacement, val type: String, val level: Int, val effect: String,
    val pending: ConstructionRule? = null) {
    val status: String get() = when {
        pending == null -> "已完成"
        level == 0 -> "建造中"
        else -> "升级中"
    }
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class GameplayCommand(val kind: String, val itemId: String = "", val quantity: Int = 1,
    val useRule: ItemUseRule? = null, val recipe: CraftRecipe? = null,
    val expedition: ExpeditionRule? = null, val land: LandPlan? = null,
    val stamina: Int = 0, val maxStamina: Int = 100, val journeyRules: MistJourneyRules? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val facilityBlueprint: FacilityBlueprint? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val placement: FacilityPlacement? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val construction: ConstructionRule? = null)

data class GameplayState(val story: StorySnapshot = StorySnapshot(), val items: List<OwnedItem> = emptyList(),
    val rules: Map<String, ItemUseRule> = emptyMap(), val recipes: Map<String, CraftRecipe> = emptyMap(),
    val learned: Set<String> = emptySet(), val stamina: Int? = null, val maxStamina: Int = 100,
    val expedition: ExpeditionRule? = null, val land: LandPlan? = null,
    val log: List<String> = emptyList(), val notices: List<String> = emptyList(),
    val journey: MistJourneyRules? = null, val routes: Map<String, ExpeditionRule> = emptyMap(),
    val explored: Set<String> = emptySet(), val moments: List<JourneyMoment> = emptyList(),
    val blueprints: Map<String, FacilityBlueprint> = emptyMap(), val facilities: Map<String, Facility> = emptyMap(),
    val quests: QuestJournal = QuestJournal())

@Serializable
data class MistJourneyRules(val stamina: Int = 30, val packWood: Int = 2, val packStone: Int = 2,
    val packHerb: Int = 1, val scoutCost: Int = 8, val scoutWood: Int = 4, val scoutStone: Int = 2,
    val torchWood: Int = 2, val upgradeWood: Int = 6, val upgradeStone: Int = 4,
    val deepCost: Int = 12, val herbRestore: Int = 10, val version: Int = 1)

data class JourneyMoment(val key: String, val title: String, val text: String, val messageId: String)
