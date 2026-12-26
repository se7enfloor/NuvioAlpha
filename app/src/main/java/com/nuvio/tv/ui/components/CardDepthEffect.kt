package com.nuvio.tv.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.CardDepthStyle
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.domain.model.CardLightStyle
import com.nuvio.tv.ui.theme.UiEffects
import kotlin.math.exp

val LocalCardDepthStyle = staticCompositionLocalOf { CardDepthStyle() }

/**
 * Card focus light. [CardLightStyle.GLASS] is in GlassFocusLight.kt; [CardLightStyle.STAGE] is as
 * Nuvio Legacy draws it since 2.0.5 (gfx.c GFX_CARD, revela.h):
 *
 * - Depth effect on: the focused card carries a thin diagonal light band. On focus it slides in
 *   from outside the bottom-left corner to its resting place in the middle (520 ms, cubic
 *   ease-out), a little brighter while it moves. With the key held (focus steps less than
 *   180 ms apart) it is born settled: a sweep on every card crossed would be noise.
 *   [CardDepthStyle.sheenStrength] is the light's strength (Legacy "Reflexo", 100 % default).
 * - Always (it belongs to focus, not to depth): cards out of focus sit at 80 % brightness, the
 *   focused one at full brightness.
 *
 * [focused] is the card's focus. Null = the caller cannot tell, and then nothing is drawn: a
 * card that never learns it has focus would stay dimmed for good.
 */
fun Modifier.nuvioCardDepth(
    shape: Shape,
    surface: CardDepthSurface,
    style: CardDepthStyle,
    fallbackBorderAlpha: Float = 0f,
    focused: Boolean? = null
): Modifier {
    val base = if (!style.isEnabledFor(surface) && fallbackBorderAlpha > 0f) {
        border(width = 1.dp, color = Color.White.copy(alpha = fallbackBorderAlpha), shape = shape)
    } else {
        this
    }
    if (focused == null) return base
    val intensity = if (style.isEnabledFor(surface)) style.sheenStrength.coerceIn(0, 100) / 100f else 0f
    val glass = if (style.lightStyle == CardLightStyle.GLASS) shape else null
    return base.focusLight(focused = focused, intensity = intensity, glass = glass)
}

/** [glass] is the card's shape for the glass light, null for the stage light. */
private fun Modifier.focusLight(focused: Boolean, intensity: Float, glass: Shape?): Modifier = composed {
    val lightMode by UiEffects.lightMode.collectAsState()
    // Legacy NV_MOLA_FOCO: 95 % in about 120 ms, no overshoot.
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = if (lightMode) androidx.compose.animation.core.snap()
        else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 625f),
        label = "cardFocusLight"
    )
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(focused, intensity, lightMode, glass != null) {
        if (!focused) {
            sweep.snapTo(0f)
            return@LaunchedEffect
        }
        val now = SystemClock.uptimeMillis()
        val held = now - LegacyFocusLight.lastFocusAt < LEGACY_SWEEP_REPEAT_MS
        LegacyFocusLight.lastFocusAt = now
        if (held || lightMode || intensity <= 0f) {
            sweep.snapTo(0f)
        } else {
            sweep.snapTo(LEGACY_SWEEP_START)
            sweep.animateTo(
                0f,
                if (glass != null) tween(GLASS_SWEEP_MS, easing = GlassSweepEasing)
                else tween(LEGACY_SWEEP_MS, easing = LegacySweepEasing)
            )
        }
    }
    drawWithContent {
        drawContent()
        val f = focus
        // cor *= 0.80 out of focus, (0.80 + 0.20 f) in it: a black veil of 20 % (1 - f).
        val veil = 0.20f * (1f - f)
        if (veil > 0.002f) drawRect(Color.Black.copy(alpha = veil))
        if (f > 0.004f && intensity > 0f) {
            if (glass != null) drawGlassLight(glass, 1f - sweep.value, f * intensity)
            else drawLegacyLightBand(sweep.value, f * intensity)
        }
    }
}

/** The resting light band at full strength, for previews (settings). */
fun DrawScope.drawLegacyFocusLightPreview(intensity: Float) {
    if (intensity > 0f) drawLegacyLightBand(0f, intensity)
}

/**
 * Legacy's specular, e = (dot(uv - 0.5, d) + sweep) * 3, light += exp(-e²) * (0.16 + 0.10 |sweep|),
 * with d = (0.5029, -0.8644) in the card's uv space. Drawn as an additive gradient whose lines of
 * equal value are the band's: along n = (d.x / w, d.y / h), the point at parameter s is
 * centre + s n / |n|², where dot(uv - 0.5, d) = s.
 */
private fun DrawScope.drawLegacyLightBand(sweep: Float, strength: Float) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val nx = LEGACY_LIGHT_DIR_X / w
    val ny = LEGACY_LIGHT_DIR_Y / h
    val n2 = nx * nx + ny * ny
    val peak = (0.16f + 0.10f * minOf(kotlin.math.abs(sweep), 1f)) * strength
    val centre = Offset(w / 2f, h / 2f)
    val sPeak = -sweep
    val sFrom = sPeak - LEGACY_BAND_REACH
    val sTo = sPeak + LEGACY_BAND_REACH
    fun at(s: Float) = Offset(centre.x + s * nx / n2, centre.y + s * ny / n2)
    val stops = Array(LEGACY_BAND_STOPS) { i ->
        val t = i / (LEGACY_BAND_STOPS - 1f)
        val s = sFrom + (sTo - sFrom) * t
        val e = (s - sPeak) * 3f
        t to Color.White.copy(alpha = (peak * exp(-e * e)).coerceIn(0f, 1f))
    }
    drawRect(
        brush = Brush.linearGradient(*stops, start = at(sFrom), end = at(sTo)),
        blendMode = BlendMode.Plus
    )
}

private object LegacyFocusLight {
    /** When focus last reached a card, to tell a held key (no sweep) from a single step. */
    var lastFocusAt = 0L
}

/** revela.h revela_saida: 1 - (1 - t)³. */
private val LegacySweepEasing = Easing { t -> val u = 1f - t; 1f - u * u * u }

private const val LEGACY_SWEEP_MS = 520
private const val LEGACY_SWEEP_REPEAT_MS = 180L
private const val LEGACY_SWEEP_START = 1f
private const val LEGACY_LIGHT_DIR_X = 0.5029f
private const val LEGACY_LIGHT_DIR_Y = -0.8644f
/** exp(-e²) is below 0.1 % past |e| = 2.6, i.e. |s - peak| = 0.87. */
private const val LEGACY_BAND_REACH = 0.9f
private const val LEGACY_BAND_STOPS = 13
