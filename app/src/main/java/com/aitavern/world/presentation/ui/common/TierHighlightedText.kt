package com.aitavern.world.presentation.ui.common

import android.graphics.LinearGradient
import android.graphics.Matrix
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aitavern.world.data.repository.TierHighlightRepository
import com.aitavern.world.domain.model.TierAppearance
import com.aitavern.world.domain.model.TierGlow
import com.aitavern.world.domain.model.TierHighlighter
import com.aitavern.world.domain.model.TierSettings
import com.aitavern.world.domain.model.TierText
import kotlin.math.PI
import kotlin.math.sin

internal val LocalTierRepository = staticCompositionLocalOf<TierHighlightRepository?> { null }
private val LocalTierValues = compositionLocalOf<Map<String, TierSettings>> { emptyMap() }
private val LocalTierSettings = compositionLocalOf { TierSettings() }
internal val LocalTierHighlighter = compositionLocalOf { TierHighlighter(TierSettings()) }
private val LocalTierClock = staticCompositionLocalOf<TierClock?> { null }

private class TierClock {
    var visibleReaders by mutableIntStateOf(0)
    var phase by mutableStateOf<() -> Float>({ 0f })
}

@Composable
fun TierHighlightHost(repository: TierHighlightRepository, content: @Composable () -> Unit) {
    val values by repository.settings.collectAsState()
    val clock = remember { TierClock() }
    if (clock.visibleReaders > 0) TierAnimation(clock)
    CompositionLocalProvider(LocalTierRepository provides repository, LocalTierValues provides values, LocalTierClock provides clock) {
        WithWorldTierRules(null, content)
    }
}

@Composable
private fun TierAnimation(clock: TierClock) {
    val transition = rememberInfiniteTransition(label = "品阶光效")
    val phase = transition.animateFloat(0f, 1f,
        animationSpec = infiniteRepeatable(tween(3_200, easing = LinearEasing), RepeatMode.Restart), label = "品阶光效位置")
    DisposableEffect(phase) {
        clock.phase = { phase.value }
        onDispose { clock.phase = { 0f } }
    }
}

@Composable
fun WithWorldTierRules(worldId: String?, content: @Composable () -> Unit) {
    val repository = LocalTierRepository.current
    val values = LocalTierValues.current
    val global = repository?.global(values) ?: TierSettings()
    val world = if (worldId == null) null else repository?.override(values, worldId)
    val chosen = world?.copy(motion = world.motion && global.motion) ?: global
    WithTierRules(chosen, content)
}

@Composable
internal fun WithTierRules(settings: TierSettings, content: @Composable () -> Unit) {
    val highlighter = remember(settings.rules) { TierHighlighter(settings) }
    CompositionLocalProvider(LocalTierSettings provides settings, LocalTierHighlighter provides highlighter, content = content)
}

@Composable
fun TierHighlightedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    tier: String? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val rich = rememberTierText(text, tier = tier)
    val rendering = rememberTierRendering(rich, color)
    val annotated = remember(rich, rendering) { AnnotatedString.Builder(rich.text).apply(rendering::addTo).toAnnotatedString() }
    Text(annotated, modifier, color = color, style = style, maxLines = maxLines,
        overflow = overflow, onTextLayout = onTextLayout)
}

@Composable
internal fun rememberTierText(text: String, streaming: Boolean = false, tier: String? = null): TierText {
    val highlighter = LocalTierHighlighter.current
    return remember(highlighter, text, streaming, tier) { highlighter.parse(text, streaming, tier) }
}

@Composable
@OptIn(ExperimentalTextApi::class)
internal fun rememberTierRendering(rich: TierText, color: Color = Color.Unspecified): TierRendering {
    val clock = LocalTierClock.current
    val motion = LocalTierSettings.current.motion && clock != null
    val fallback = if (color != Color.Unspecified) color else LocalContentColor.current
    val background = MaterialTheme.colorScheme.surface
    val prepared = remember(rich, motion, fallback, background) {
        rich.spans.map { span ->
            val appearance = span.appearance
            val colors = appearance.colors(fallback, background)
            val shadow = if (appearance.glow == TierGlow.NONE) null else Shadow(
                color = colors.first().copy(alpha = if (background.luminance() > .5f) .22f else .55f),
                blurRadius = if (appearance.glow == TierGlow.HALO) 4f else 6f,
            )
            val animated = motion && appearance.glow.animated
            val palette = if (animated && colors.size == 1) {
                listOf(colors.first(), lerp(colors.first(), fallback, .35f), colors.first())
            } else colors
            PreparedTierSpan(span.start, span.end, palette, appearance.glow, shadow, animated)
        }
    }
    val phase = if (clock != null && prepared.any { it.animated }) {
        DisposableEffect(clock) {
            clock.visibleReaders++
            onDispose { clock.visibleReaders-- }
        }
        // Refresh the paint at bounded intervals so Android rebuilds the text shader.
        val frame by remember(clock) { derivedStateOf { (clock.phase() * 72).toInt() } }
        frame / 72f
    } else 0f
    return remember(prepared, phase) {
        TierRendering(prepared.map { it.atPhase(phase) })
    }
}

internal data class StyledTierSpan(val start: Int, val end: Int, val style: SpanStyle)

@OptIn(ExperimentalTextApi::class)
private class PreparedTierSpan(
    private val start: Int, private val end: Int, private val palette: List<Color>,
    private val glow: TierGlow, private val shadow: Shadow?, val animated: Boolean,
) {
    private val static = makeSpan(0f)

    fun atPhase(phase: Float): StyledTierSpan = if (animated && phase != 0f) makeSpan(phase) else static

    private fun makeSpan(phase: Float): StyledTierSpan {
        val activeShadow = if (animated && shadow != null && (glow == TierGlow.PULSE || glow == TierGlow.IRIDESCENT)) {
            val breath = .65f + .35f * (1f + kotlin.math.cos(phase * 2f * PI.toFloat())) / 2f
            Shadow(color = shadow.color.copy(alpha = shadow.color.alpha * breath), offset = shadow.offset,
                blurRadius = shadow.blurRadius * breath)
        } else shadow
        val style = if (palette.size == 1) SpanStyle(color = palette.first(), shadow = activeShadow)
        else SpanStyle(brush = TierShaderBrush(palette, glow, phase), shadow = activeShadow)
        return StyledTierSpan(start, end, style)
    }
}

internal class TierRendering(private val spans: List<StyledTierSpan>) {
    fun addTo(builder: AnnotatedString.Builder) {
        spans.forEach { builder.addStyle(it.style, it.start, it.end) }
    }
}

@Composable
internal fun tierCardBorder(text: String, tier: String? = null): BorderStroke {
    val rich = rememberTierText(text, tier = tier)
    val appearance = rich.spans.firstOrNull { it.appearance.glow != TierGlow.NONE }?.appearance
        ?: return CardDefaults.outlinedCardBorder()
    val hues = appearance.colors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surface)
    val colors = if (hues.size > 1) hues else listOf(hues.first(), hues.first())
    return BorderStroke(1.dp, Brush.linearGradient(colors.mapIndexed { index, color -> color.copy(alpha = if (index == 0) .58f else .32f) }))
}

@Composable
internal fun TierBadge(tier: String) {
    val appearance = LocalTierHighlighter.current.appearance(tier)
    val tint = appearance?.colors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surface)?.firstOrNull()
        ?: MaterialTheme.colorScheme.primary
    Surface(shape = MaterialTheme.shapes.small, color = tint.copy(alpha = .10f)) {
        TierHighlightedText(tier, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), tier = tier,
            color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
    }
}

private fun TierAppearance.colors(fallback: Color, background: Color): List<Color> {
    val supplied = gradient.ifEmpty { listOfNotNull(color) }
    return if (supplied.isEmpty()) listOf(fallback) else supplied.map { value ->
        val color = Color(android.graphics.Color.parseColor(value))
        val light = background.luminance() > .5f
        if (light && color.luminance() > .19f) lerp(color, Color.Black, .30f) else color
    }
}

private class TierShaderBrush(colors: List<Color>, private val glow: TierGlow, private val phase: Float) : ShaderBrush() {
    private val palette = colors.map(Color::toArgb).toIntArray()

    override fun createShader(size: Size): Shader {
        val width = size.width.coerceAtLeast(1f)
        val slope = (size.height.coerceAtLeast(1f) * .25f).coerceAtMost(width * .35f)
        val offset = when (glow) {
            TierGlow.PULSE -> width * .22f * sin(phase * 2f * PI.toFloat())
            else -> width * phase * 2f
        }
        return LinearGradient(0f, 0f, width, slope, palette, null, android.graphics.Shader.TileMode.MIRROR).apply {
            if (offset != 0f) setLocalMatrix(Matrix().apply { setTranslate(offset, 0f) })
        }
    }
}
