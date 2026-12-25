package com.nuvio.tv.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Box
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Scale
import coil3.size.Size
import coil3.transform.Transformation
import com.nuvio.tv.ui.util.StackBlur
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private const val SHADE_WIDTH = 48
private const val SHADE_HEIGHT = 60
private const val SHADE_BLUR_RADIUS = 4

/**
 * The bottom of a spotlight card, as on Apple TV: the art goes out of focus there and takes a dark
 * tone of its own colour, so the centred logo and facts read on it. The blur is made once, on a
 * tiny copy of the art, and only scaled up when drawn.
 * Until it has loaded, and while [artHidden] (a trailer covers the art), [fallback] is drawn instead.
 */
@Composable
internal fun SpotlightShade(
    imageUrl: String?,
    revalidationKey: Int,
    artHidden: Boolean,
    fallback: Brush,
    /** Which part of the art the card shows, as in its own image. */
    biasX: Float = 0f,
    biasY: Float = 0f
) {
    val context = LocalContext.current
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    val shadeAlpha = animateFloatAsState(
        targetValue = if (loaded && !artHidden) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "spotlightShade"
    )
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val rest = 1f - shadeAlpha.value
                if (rest > 0f) {
                    drawRect(brush = fallback, alpha = rest)
                    drawRect(brush = fallback, alpha = rest)
                }
            }
    )
    if (imageUrl.isNullOrBlank()) return
    val model = remember(context, imageUrl, revalidationKey, biasX, biasY) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(SHADE_WIDTH * 2, SHADE_HEIGHT * 2)
            .scale(Scale.FILL)
            .allowHardware(false)
            .memoryCacheKey("${imageUrl}_spotlightShade_${biasX}_${biasY}_v$revalidationKey")
            .transformations(SpotlightShadeTransformation(biasX, biasY))
            .build()
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        onSuccess = { loaded = true },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shadeAlpha.value }
    )
}

/** Turns card art into the see-through overlay [SpotlightShade] draws over the sharp art. */
private class SpotlightShadeTransformation(private val biasX: Float, private val biasY: Float) : Transformation() {
    override val cacheKey: String = "spotlight_shade_v3_${biasX}_$biasY"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = SHADE_WIDTH
        val h = SHADE_HEIGHT
        // The same crop as the card.
        val scale = max(w.toFloat() / input.width, h.toFloat() / input.height)
        val cropW = (w / scale).roundToInt().coerceIn(1, input.width)
        val cropH = (h / scale).roundToInt().coerceIn(1, input.height)
        val left = ((input.width - cropW) * (1f + biasX) / 2f).roundToInt().coerceIn(0, input.width - cropW)
        val top = ((input.height - cropH) * (1f + biasY) / 2f).roundToInt().coerceIn(0, input.height - cropH)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            input,
            Rect(left, top, left + cropW, top + cropH),
            Rect(0, 0, w, h),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        StackBlur.blur(pixels, w, h, SHADE_BLUR_RADIUS)
        SpotlightShadeColors.apply(pixels, w, h)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}

internal object SpotlightShadeColors {
    private const val MIN_DARKNESS = 0.42f
    private const val MAX_DARKNESS = 0.9f
    /** Contrast of white text on the shaded art. Higher is darker; 12.5 turned pink art maroon. */
    private const val TEXT_CONTRAST = 10f
    private const val TINT_LEVEL = 0.22f
    /** Share of the blurred art at the bottom; the sharp art keeps showing through the rest. */
    private const val MAX_BLUR = 0.85f

    /** How strongly the dark tone covers art whose text area averages this colour (0..255). */
    fun darknessFor(r: Float, g: Float, b: Float): Float {
        var darkness = MIN_DARKNESS
        while (darkness < MAX_DARKNESS) {
            val keep = 1f - darkness * (1f - TINT_LEVEL)
            val luminance = 0.2126f * linear(r * keep) + 0.7152f * linear(g * keep) + 0.0722f * linear(b * keep)
            if (1.05f / (luminance + 0.05f) >= TEXT_CONTRAST) break
            darkness += 0.02f
        }
        return darkness
    }

    /** Replaces opaque blurred art with the overlay: clear at the top, blurred and dark at the bottom. */
    fun apply(pixels: IntArray, w: Int, h: Int) {
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        val textTop = (h * 0.72f).toInt()
        for (i in textTop * w until h * w) {
            rSum += (pixels[i] shr 16) and 0xff
            gSum += (pixels[i] shr 8) and 0xff
            bSum += pixels[i] and 0xff
        }
        val count = ((h - textTop) * w).coerceAtLeast(1)
        val r = rSum / count
        val g = gSum / count
        val b = bSum / count
        val darkness = darknessFor(r, g, b)
        for (y in 0 until h) {
            val pos = (y + 0.5f) / h
            val blur = MAX_BLUR * ramp(pos, 0.60f, 0.82f)
            val dark = darkness * ramp(pos, 0.54f, 0.76f) + 0.06f * ramp(pos, 0.76f, 1f)
            val alpha = 1f - (1f - blur) * (1f - dark)
            // The dark tone lies over the blurred art; both are merged into one see-through colour.
            val tintShare = if (alpha > 0f) dark / alpha else 0f
            for (x in 0 until w) {
                val i = y * w + x
                val p = pixels[i]
                fun mix(channel: Int, average: Float) =
                    (channel * (1f - tintShare) + average * TINT_LEVEL * tintShare).roundToInt().coerceIn(0, 255)
                pixels[i] = ((alpha * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                    (mix((p shr 16) and 0xff, r) shl 16) or
                    (mix((p shr 8) and 0xff, g) shl 8) or
                    mix(p and 0xff, b)
            }
        }
    }

    private fun ramp(value: Float, from: Float, to: Float) = ((value - from) / (to - from)).coerceIn(0f, 1f)

    private fun linear(channel: Float): Float {
        val c = channel / 255f
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
}
