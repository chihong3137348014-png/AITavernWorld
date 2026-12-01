package com.aitavern.world.presentation.ui.module

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import com.aitavern.world.data.entity.ModuleEntity
import com.aitavern.world.data.repository.AtlasKinds
import com.aitavern.world.presentation.ui.common.AppIcons

internal fun moduleTypeLabel(type: String): String = when (type) {
    "PEOPLE_PANEL" -> "人物探视"
    "SHOP" -> "商店"
    "INVENTORY" -> "背包"
    "RELATIONSHIP" -> "角色关系"
    "DICE" -> "骰子检定"
    "QUEST" -> "任务"
    "ECONOMY" -> "经济"
    "COMBAT" -> "战斗"
    "CRAFTING" -> "制作"
    "TERRITORY" -> "领地"
    "EXPLORATION" -> "探索"
    "JOURNEY" -> "旅程"
    "CUSTOM" -> "自定义"
    else -> com.aitavern.world.data.repository.AtlasKinds.names[type] ?: type.ifBlank { "自定义" }
}

internal fun ModuleEntity.catalogDescription(): String = when (id) {
    AtlasKinds.moduleId(AtlasKinds.PLACES) -> "按地区浏览当前存档的剧情地图，也可查阅世界设定和存档笔记。"
    AtlasKinds.moduleId(AtlasKinds.FACTIONS) -> "登记阵营，记录它与玩家的关系和近况。可以查阅预置阵营设定。"
    else -> description
}

@Composable
internal fun ModuleSymbol(type: String, tideTile: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(color = if (tideTile) colors.surface else colors.primaryContainer, shape = RoundedCornerShape(if (tideTile) 13.dp else 17.dp)) {
        Icon(when (type) {
            "SHOP" -> AppIcons.Shop
            "INVENTORY" -> AppIcons.Backpack
            "RELATIONSHIP" -> AppIcons.Relationship
            "DICE" -> AppIcons.Dice
            "TERRITORY" -> AppIcons.Territory
            "EXPLORATION" -> AppIcons.Explore
            "CRAFTING" -> AppIcons.Workshop
            "JOURNEY" -> AppIcons.World
            else -> PlayableModule.fromType(type)?.icon ?: AppIcons.Modules
        }, null, (if (tideTile) Modifier else Modifier.background(Brush.linearGradient(listOf(colors.primaryContainer,
            colors.secondaryContainer)))).padding(12.dp).size(24.dp), tint = if (tideTile) colors.onSurface else colors.primary)
    }
}

@Composable
internal fun ModuleAvailability(playable: Boolean) {
    Surface(color = if (playable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small) {
        Text(if (playable) "可使用" else "待接入", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (playable) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
