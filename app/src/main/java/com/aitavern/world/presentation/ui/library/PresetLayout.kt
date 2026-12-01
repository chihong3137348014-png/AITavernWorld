package com.aitavern.world.presentation.ui.library

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal val PresetPaper: Color @Composable get() = MaterialTheme.colorScheme.background
internal val PresetTile: Color @Composable get() = MaterialTheme.colorScheme.surface

@Composable
internal fun PresetStyle(content: @Composable () -> Unit) {
    val view = LocalView.current
    val paper = MaterialTheme.colorScheme.background
    val lightBars = paper.luminance() > .5f
    var ancestor: Any? = view
    var dialogWindow: Window? = null
    while (ancestor != null && dialogWindow == null) {
        dialogWindow = (ancestor as? DialogWindowProvider)?.window
        ancestor = when (val node = ancestor) {
            is View -> node.parent
            is ViewParent -> node.parent
            else -> null
        }
    }
    var context = view.context
    while (context is ContextWrapper && context !is Activity) context = context.baseContext
    val activityWindow = (context as? Activity)?.window
    val window = dialogWindow ?: activityWindow
    DisposableEffect(window, paper, lightBars) {
        val oldStatus = window?.statusBarColor
        val oldNavigation = window?.navigationBarColor
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val oldLightStatus = controller?.isAppearanceLightStatusBars
        val oldLightNavigation = controller?.isAppearanceLightNavigationBars
        window?.statusBarColor = paper.toArgb()
        window?.navigationBarColor = paper.toArgb()
        dialogWindow?.setDimAmount(0f)
        controller?.isAppearanceLightStatusBars = lightBars
        controller?.isAppearanceLightNavigationBars = lightBars
        onDispose {
            if (oldStatus != null) window.statusBarColor = oldStatus
            if (oldNavigation != null) window.navigationBarColor = oldNavigation
            if (oldLightStatus != null) controller?.isAppearanceLightStatusBars = oldLightStatus
            if (oldLightNavigation != null) controller?.isAppearanceLightNavigationBars = oldLightNavigation
        }
    }
    SideEffect {
        window?.statusBarColor = paper.toArgb()
        window?.navigationBarColor = paper.toArgb()
        window?.let { WindowCompat.getInsetsController(it, it.decorView) }.also { controller ->
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
        }
        // Compose handles IME insets; Android must not additionally pan this whole dialog.
        dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        dialogWindow?.setDimAmount(0f)
        val activeWindow = window
        if (activeWindow != null) view.post {
            if (view.isAttachedToWindow) {
                WindowCompat.getInsetsController(activeWindow, activeWindow.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        if (activityWindow != null && activityWindow != window) {
            WindowCompat.getInsetsController(activityWindow, activityWindow.decorView).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    content()
}

@Composable
internal fun PresetAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}
