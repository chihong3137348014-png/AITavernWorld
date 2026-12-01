package com.aitavern.world.presentation.ui.module

import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.presentation.ui.common.AppIcons
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.json.*

/** Only capabilities with a real native destination are offered as playable additions. */
enum class PlayableModule(val type: String, val title: String, val icon: ImageVector, val route: String) {
    PEOPLE_PANEL("PEOPLE_PANEL", "人物探视", AppIcons.Relationship, "people"),
    SPECIAL_FORMATS(com.aitavern.world.domain.engine.module.SpecialFormats.TYPE, "特殊格式", AppIcons.Modules, "chat"),
    ATLAS_PEOPLE("ATLAS_PEOPLE", "人物档案", AppIcons.Relationship, "atlas"),
    ATLAS_PLACES("ATLAS_PLACES", "地点志", AppIcons.World, "atlas"),
    ATLAS_EVENTS("ATLAS_EVENTS", "事件簿", AppIcons.Library, "atlas"),
    ATLAS_ABILITIES("ATLAS_ABILITIES", "能力图鉴", AppIcons.Preset, "atlas"),
    ATLAS_FACTIONS("ATLAS_FACTIONS", "阵营志", AppIcons.Territory, "atlas"),
    SHOP("SHOP", "商店", AppIcons.Shop, "shop"),
    INVENTORY("INVENTORY", "背包", AppIcons.Backpack, "inventory"),
    QUEST("QUEST", "任务", AppIcons.Library, "quests"),
    TERRITORY("TERRITORY", "领地", AppIcons.Territory, "gameplay"),
    EXPLORATION("EXPLORATION", "探索", AppIcons.Explore, "gameplay"),
    CRAFTING("CRAFTING", "制作", AppIcons.Workshop, "gameplay"),
    JOURNEY("JOURNEY", "旅程", AppIcons.World, "gameplay");
    companion object {
        fun isLegacyOnly(type: String?) = type == "EXPLORATION" || type == "JOURNEY"
        fun fromType(type: String?) = values().firstOrNull { it.type == type }
        fun fromInstance(instance: WorldModuleEntity, libraryType: String? = null): PlayableModule? {
            val snapshotType = runCatching { Json.parseToJsonElement(instance.instanceData).jsonObject["moduleType"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            return fromType(snapshotType ?: libraryType ?: when (instance.moduleId) {
                "module_shop" -> "SHOP"; "module_inventory" -> "INVENTORY"; else -> null
            })
        }
    }
}
