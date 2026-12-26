package com.nuvio.tv.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val GLASS_SWEEP_MS = 550
internal val GlassSweepEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * The glass light of Stremio Origin (gfx.c FS_GLARE, widgets.c lift_end), redrawn without a shader:
 * a wide soft band with a thin bright streak behind it crosses the card from left to right and rests
 * faintly near the far edge. Unlike the original the streak has a soft shade on both sides and keeps
 * most of its light at the bottom, so it also shows on a white logo. The rim is lit, more at the top, and a small glint sits top left.
 * [progress] is the crossing, 0..1.
 */
internal fun DrawScope.drawGlassLight(shape: Shape, progress: Float, strength: Float) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f || strength <= 0f) return
    val q = progress.coerceIn(0f, 1f)
    val light = GlassLight.brightness(q) * strength
    val position = GlassLight.position(q)

    drawRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 24f / 255f * strength), Color.Transparent))
    )

    // The band's picture already has its slant and its fade towards the bottom, so it only slides.
    clipRect {
        drawImage(
            image = GlassLight.band,
            dstOffset = IntOffset(((GlassLight.SLANT_SPAN * position + GlassLight.BAND_FROM) * w).roundToInt(), 0),
            dstSize = IntSize((GlassLight.BAND_SPAN * w).roundToInt(), h.roundToInt()),
            alpha = light.coerceIn(0f, 1f)
        )
    }

    val rim = 1.5.dp.toPx()
    inset(rim / 2f) {
        drawOutline(
            outline = shape.createOutline(size, layoutDirection, this),
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = light * 0.8f), Color.White.copy(alpha = light * 0.8f * 0.35f))
            ),
            style = Stroke(rim)
        )
    }

    val glint = 0.9f * light * (0.35f + 0.65f * (1f - GlassLight.smoothStep(0.3f, abs(position - 0.12f))))
    val centre = Offset((0.12f + 0.05f * position) * w, 0.09f * h)
    val reach = 0.24f * w
    withTransform({
        clipRect()
        rotate(24.2f, centre)
        scale(1f, 9f / 22f, centre)
    }) {
        drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = glint),
                0.25f to Color.White.copy(alpha = glint * 0.70f),
                0.5f to Color.White.copy(alpha = glint * 0.25f),
                0.75f to Color.White.copy(alpha = glint * 0.04f),
                1f to Color.Transparent,
                center = centre,
                radius = reach
            ),
            radius = reach,
            center = centre
        )
    }
}

internal object GlassLight {
    /** Across the card, the slanted band covers the card's width and 0.45 of it for the slant. */
    const val SLANT_SPAN = 1.45f
    private const val SLANT = 0.45f
    /** Where the band's picture starts and how wide it is, in card widths, for a band at 0. */
    const val BAND_FROM = -0.84f
    const val BAND_SPAN = 1.23f
    /** Narrow enough to stay inside the band's picture. */
    private const val SHADE_REACH = 0.098f
    private const val BAND_WIDTH_PX = 256
    private const val BAND_HEIGHT_PX = 96

    fun position(progress: Float): Float = -0.2f + progress

    /** Soft as it crosses, then its faint rest. */
    fun brightness(progress: Float): Float = (40f * progress + 56f * sin(PI.toFloat() * progress)) / 255f

    /** 0 at 0, 1 from [edge] on. */
    fun smoothStep(edge: Float, value: Float): Float {
        val t = (value / edge).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** How bright the band is at [distance] from its middle (along the slant), [y] down the card (0..1). */
    fun bandLight(distance: Float, y: Float): Float {
        val wide = 1f - smoothStep(0.26f, abs(distance))
        val thin = 1f - smoothStep(0.035f, abs(distance + 0.17f))
        return ((0.6f * wide * wide + thin) * (1f - 0.3f * y)).coerceIn(0f, 1f)
    }

    /** How dark the shade beside the thin streak is at [distance]; nothing under the streak itself. */
    fun bandShade(distance: Float): Float {
        val away = abs(distance + 0.17f)
        return 0.9f * smoothStep(0.035f, away) * (1f - smoothStep(SHADE_REACH, away))
    }

    /** Drawn once and shared by every card. */
    val band: ImageBitmap by lazy {
        val pixels = IntArray(BAND_WIDTH_PX * BAND_HEIGHT_PX)
        for (row in 0 until BAND_HEIGHT_PX) {
            val y = (row + 0.5f) / BAND_HEIGHT_PX
            for (column in 0 until BAND_WIDTH_PX) {
                val x = BAND_FROM + (column + 0.5f) / BAND_WIDTH_PX * BAND_SPAN
                val distance = (x + SLANT * (1f - y)) / SLANT_SPAN
                // The white light laid over the black shade, as one picture.
                val light = bandLight(distance, y)
                val alpha = light + bandShade(distance) * (1f - light)
                val grey = if (alpha > 0f) (light / alpha * 255f).roundToInt() else 255
                pixels[row * BAND_WIDTH_PX + column] =
                    ((alpha * 255f).roundToInt() shl 24) or (grey shl 16) or (grey shl 8) or grey
            }
        }
        Bitmap.createBitmap(pixels, BAND_WIDTH_PX, BAND_HEIGHT_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
