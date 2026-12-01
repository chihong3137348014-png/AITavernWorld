package com.aitavern.world.presentation.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.ui.common.AppIcons
import com.aitavern.world.presentation.ui.common.TideAccent
import com.aitavern.world.presentation.ui.common.tideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier

enum class MainDestination(val route: String, val title: String, val icon: ImageVector) {
    WORLDS("worlds", "世界", AppIcons.World),
    LIBRARY("library", "资料库", AppIcons.Library),
    MODULES("modules", "模块库", AppIcons.Modules),
    WORKSHOP("workshop", "工坊", AppIcons.Workshop);

    companion object {
        fun fromRoute(route: String?): MainDestination? = values().firstOrNull { it.route == route?.substringBefore('?') }
    }
}

@Composable
fun MainNavigationBar(selected: MainDestination, onSelect: (MainDestination) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().background(colors.background).navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            shape = RoundedCornerShape(21.dp), color = colors.surface,
            border = BorderStroke(.5.dp, colors.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(4.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                MainDestination.entries.forEach { destination ->
                    val active = selected == destination
                    val scale by animateFloatAsState(if (active) 1.06f else 1f, label = "tab-icon-scale")
                    val accent = tideAccent(when (destination) {
                        MainDestination.WORLDS -> TideAccent.MINT
                        MainDestination.LIBRARY -> TideAccent.BLUE
                        MainDestination.MODULES -> TideAccent.APRICOT
                        MainDestination.WORKSHOP -> TideAccent.LILAC
                    })
                    val color = if (active) accent.text else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (active) accent.surface else Color.Transparent)
                            .selectable(active, role = Role.Tab, onClick = { if (!active) onSelect(destination) })
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(destination.icon, null, Modifier.size(21.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = color)
                        Text(destination.title, style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center, color = color)
                    }
                }
            }
        }
    }
}
