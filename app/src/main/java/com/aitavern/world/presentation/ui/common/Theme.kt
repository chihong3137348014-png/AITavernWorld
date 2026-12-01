package com.aitavern.world.presentation.ui.common

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.aitavern.world.R

internal val ProductFontFamily = FontFamily(Font(R.font.lxgw_zhenkai))

private fun Typography.withProductFont() = copy(
    displayLarge = displayLarge.copy(fontFamily = ProductFontFamily),
    displayMedium = displayMedium.copy(fontFamily = ProductFontFamily),
    displaySmall = displaySmall.copy(fontFamily = ProductFontFamily),
    headlineLarge = headlineLarge.copy(fontFamily = ProductFontFamily),
    headlineMedium = headlineMedium.copy(fontFamily = ProductFontFamily),
    headlineSmall = headlineSmall.copy(fontFamily = ProductFontFamily),
    titleLarge = titleLarge.copy(fontFamily = ProductFontFamily),
    titleMedium = titleMedium.copy(fontFamily = ProductFontFamily),
    titleSmall = titleSmall.copy(fontFamily = ProductFontFamily),
    bodyLarge = bodyLarge.copy(fontFamily = ProductFontFamily),
    bodyMedium = bodyMedium.copy(fontFamily = ProductFontFamily),
    bodySmall = bodySmall.copy(fontFamily = ProductFontFamily),
    labelLarge = labelLarge.copy(fontFamily = ProductFontFamily),
    labelMedium = labelMedium.copy(fontFamily = ProductFontFamily),
    labelSmall = labelSmall.copy(fontFamily = ProductFontFamily),
)

private val LightTide = lightColorScheme(
    primary = Color(0xFF164D43), onPrimary = Color(0xFFFFF9EC),
    primaryContainer = Color(0xFFDBEADD), onPrimaryContainer = Color(0xFF285444),
    secondary = Color(0xFF254C61), onSecondary = Color(0xFFFFFBF4),
    secondaryContainer = Color(0xFFDCE8EF), onSecondaryContainer = Color(0xFF254C61),
    tertiary = Color(0xFF74462B), onTertiary = Color(0xFFFFF9EC),
    tertiaryContainer = Color(0xFFF4DFC8), onTertiaryContainer = Color(0xFF74462B),
    background = Color(0xFFF4F1EB), onBackground = Color(0xFF222D2B),
    surface = Color(0xFFFCF9F2), onSurface = Color(0xFF222D2B),
    surfaceVariant = Color(0xFFEAE8E0), onSurfaceVariant = Color(0xFF52615B),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF748078), outlineVariant = Color(0xFFE2DFD6),
    inverseSurface = Color(0xFF293634), inverseOnSurface = Color(0xFFF4F1EB), inversePrimary = Color(0xFFA8D7C7),
    error = Color(0xFFAD2828), onError = Color.White,
    errorContainer = Color(0xFFFCE9E9), onErrorContainer = Color(0xFF6F1D1D),
)

private val DarkTide = darkColorScheme(
    primary = Color(0xFFA8D7C7), onPrimary = Color(0xFF153A33),
    primaryContainer = Color(0xFF253F35), onPrimaryContainer = Color(0xFFC9E9D6),
    secondary = Color(0xFFAFD5E8), onSecondary = Color(0xFF193543),
    secondaryContainer = Color(0xFF263B49), onSecondaryContainer = Color(0xFFD4EBF5),
    tertiary = Color(0xFFF0C29E), onTertiary = Color(0xFF4B2917),
    tertiaryContainer = Color(0xFF4B3829), onTertiaryContainer = Color(0xFFF8DDC1),
    background = Color(0xFF172321), onBackground = Color(0xFFEDEEE6),
    surface = Color(0xFF202D2A), onSurface = Color(0xFFEDEEE6),
    surfaceVariant = Color(0xFF2D3A35), onSurfaceVariant = Color(0xFFBAC8BF),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF879990), outlineVariant = Color(0xFF42524A),
    inverseSurface = Color(0xFFE6EBE3), inverseOnSurface = Color(0xFF26322E), inversePrimary = Color(0xFF164D43),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5E1815),
    errorContainer = Color(0xFF742824), onErrorContainer = Color(0xFFFFDAD5),
)
private val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 27.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
)
private val TideTypography = AppTypography.copy(
    headlineLarge = AppTypography.headlineLarge.copy(fontWeight = FontWeight.Bold),
).withProductFont()

private val LocalTideDark = staticCompositionLocalOf { false }

internal val TideCoverInk = Color(0xFF122E32)
internal val TideCoverText = Color(0xFFFFF9EC)
internal val TideCoverAction = Color(0xFFF4CF87)
internal val TideCoverActionInk = Color(0xFF222D2B)

internal enum class TideAccent { MINT, BLUE, APRICOT, LILAC }
internal data class TideAccentColors(val surface: Color, val text: Color)

@Composable
internal fun tideAccent(accent: TideAccent): TideAccentColors {
    val colors = MaterialTheme.colorScheme
    return when (accent) {
        TideAccent.MINT -> TideAccentColors(colors.primaryContainer, colors.onPrimaryContainer)
        TideAccent.BLUE -> TideAccentColors(colors.secondaryContainer, colors.onSecondaryContainer)
        TideAccent.APRICOT -> TideAccentColors(colors.tertiaryContainer, colors.onTertiaryContainer)
        TideAccent.LILAC -> if (LocalTideDark.current) TideAccentColors(Color(0xFF3C324C), Color(0xFFEAE0F7))
            else TideAccentColors(Color(0xFFE8E1F1), Color(0xFF4F3D68))
    }
}

@Composable
fun StarDreamTheme(darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkTide else LightTide
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalTideDark provides darkTheme) {
        MaterialTheme(colorScheme = colors, typography = TideTypography,
            shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp)),
            content = content)
    }
}
