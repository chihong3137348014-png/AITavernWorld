package com.aitavern.world.presentation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubpageToolbar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit,
    accent: TideAccent,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    val scheme = MaterialTheme.colorScheme
    val tone = tideAccent(accent)
    Surface(color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(windowInsets), contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().heightIn(min = 62.dp)
                .padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = tone.surface, contentColor = tone.text, shape = MaterialTheme.shapes.medium) {
                    navigationIcon()
                }
                Box(Modifier.weight(1f).semantics { heading() }) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), title)
                }
                Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

@Composable
internal fun SubpagePanel(
    accent: TideAccent,
    modifier: Modifier = Modifier,
    title: String? = null,
    outlined: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tone = tideAccent(accent)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = scheme.surface,
        border = if (outlined) BorderStroke(1.dp, scheme.outlineVariant) else null) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title?.let {
                Surface(color = tone.surface, contentColor = tone.text, shape = MaterialTheme.shapes.small) {
                    Text(it, Modifier.padding(horizontal = 10.dp, vertical = 5.dp).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            content()
        }
    }
}
