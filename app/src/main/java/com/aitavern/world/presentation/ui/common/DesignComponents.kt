package com.aitavern.world.presentation.ui.common

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CompactToolbar(
    title: String? = null,
    navigation: (@Composable () -> Unit)? = null,
    tideHeading: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = MaterialTheme.colorScheme.onBackground,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = containerColor, contentColor = contentColor) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigation?.invoke()
            if (title == null) Spacer(Modifier.weight(1f))
            else Text(title, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                style = if (tideHeading) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
    }
}

@Composable
internal fun ShelfTabs(labels: List<String>, selected: Int, accent: TideAccent = TideAccent.BLUE, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selectedColors = tideAccent(accent)
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(IntrinsicSize.Min)
        .clip(RoundedCornerShape(16.dp)).background(colors.surface)
        .padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        labels.forEachIndexed { index, label ->
            val background by animateColorAsState(if (selected == index) selectedColors.surface else Color.Transparent,
                tween(180), label = "shelf-tab-color")
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .background(background).selectable(selected == index, role = Role.Tab, onClick = { onSelect(index) })
                .padding(horizontal = 4.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected == index) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected != index) colors.onSurfaceVariant else selectedColors.text,
                    textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun ShelfSearch(value: String, onValueChange: (String) -> Unit, label: String) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(value, onValueChange, Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); keyboard?.hide() }),
        label = { Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(21.dp)) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) {
            Icon(Icons.Outlined.Close, "清除搜索", Modifier.size(20.dp))
        } }, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary,
            unfocusedContainerColor = colors.surface,
            focusedContainerColor = colors.surface))
}

@Composable
internal fun tideTonalButtonColors() = tideAccent(TideAccent.MINT).let { tone ->
    ButtonDefaults.filledTonalButtonColors(
        containerColor = tone.surface, contentColor = tone.text,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun tidePrimaryButtonColors() = tideAccent(TideAccent.MINT).let { tone ->
    ButtonDefaults.buttonColors(disabledContainerColor = tone.surface,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TideTonalField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: @Composable () -> Unit, placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null, enabled: Boolean = true,
    singleLine: Boolean = false, minLines: Int = 1, maxLines: Int = Int.MAX_VALUE, isError: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val tone = tideAccent(TideAccent.MINT)
    OutlinedTextField(value, onValueChange, modifier, enabled = enabled, label = label,
        placeholder = placeholder, supportingText = supportingText, isError = isError,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines, shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = tone.surface, unfocusedContainerColor = scheme.surface,
            disabledContainerColor = scheme.surface, errorContainerColor = scheme.surface,
            focusedBorderColor = tone.text.copy(alpha = .45f), unfocusedBorderColor = Color.Transparent,
            disabledBorderColor = Color.Transparent, unfocusedLabelColor = scheme.onSurfaceVariant,
        ))
}
