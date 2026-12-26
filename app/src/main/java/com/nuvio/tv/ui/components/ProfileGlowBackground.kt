package com.nuvio.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb

private val GlowBase = Color(0xFF0D0E10)
private const val GLOW_ANIMATION_MS = 520
private const val COOL_HUE = 220f
private const val WARM_HUE = 40f

/** Where the main light stood when a profile was picked, so the startup splash continues from it. */
internal var lastProfileGlowPosition = 0f
    private set

/**
 * NuvioTV fork: soft stage lights in the profile's color, shared by the profile screens and the startup splash.
 * [position] runs from 0 (first profile, light on the left) to 1 (last profile, light on the right).
 */
@Composable
internal fun ProfileGlowBackground(color: Color, position: Float, modifier: Modifier = Modifier) {
    SideEffect { lastProfileGlowPosition = position }
    val animatedColor by animateColorAsState(color, tween(GLOW_ANIMATION_MS), label = "profileGlowColor")
    val animatedPosition by animateFloatAsState(position, tween(GLOW_ANIMATION_MS), label = "profileGlowPosition")
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val p = animatedPosition
                drawRect(GlowBase)
                drawGlow(animatedColor, 0.62f, Offset(0.20f + 0.58f * p, 0.04f), Size(0.62f, 0.64f))
                drawGlow(animatedColor.turnedTowards(COOL_HUE, 70f), 0.50f, Offset(0.74f - 0.52f * p, -0.06f), Size(0.56f, 0.54f))
                drawGlow(animatedColor.turnedTowards(WARM_HUE, 45f), 0.24f, Offset(0.58f - 0.12f * p, 1.08f), Size(0.70f, 0.46f))
            }
    )
}

/** An elliptical light; [center] and [radius] are fractions of the screen. */
private fun DrawScope.drawGlow(color: Color, strength: Float, center: Offset, radius: Size) {
    val middle = Offset(size.width * center.x, size.height * center.y)
    val radiusX = size.width * radius.width
    val stretch = size.height * radius.height / radiusX
    val brush = Brush.radialGradient(
        0f to color.copy(alpha = strength),
        0.42f to color.copy(alpha = strength * 0.42f),
        0.74f to color.copy(alpha = strength * 0.10f),
        1f to color.copy(alpha = 0f),
        center = middle,
        radius = radiusX
    )
    scale(scaleX = 1f, scaleY = stretch, pivot = middle) { drawCircle(brush, radiusX, middle) }
}

private fun Color.turnedTowards(targetHue: Float, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    val distance = (targetHue - hsv[0] + 540f) % 360f - 180f
    val hue = (hsv[0] + distance.coerceIn(-degrees, degrees) + 360f) % 360f
    return Color.hsv(hue, hsv[1], hsv[2])
}
