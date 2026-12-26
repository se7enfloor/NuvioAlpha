package com.nuvio.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

internal const val SLIDE_MS = 240

/** Room between a [SlidingPill] and the end of the row it stands in. */
internal val PillRowEnd = 5.dp

/** Under the faint thumb: solid, so nothing shows through it. */
private val ThumbBase = Color(0xFF26242A)
internal val SlideEasing = CubicBezierEasing(0.3f, 0.9f, 0.3f, 1f)

/**
 * All options of a setting side by side in a thin outlined pill, with a thumb that slides to the
 * chosen one: in the theme's colour while its row is in focus, a fainter one otherwise. It only shows the choice;
 * the row it stands in takes focus and keys. [ringed] puts a thin ring around it, for a pill that is
 * picked on its own while its row shows no focus.
 * [option] draws one option in the colour it is given.
 */
@Composable
internal fun SlidingPill(
    count: Int,
    selected: Int,
    focused: Boolean,
    width: Dp,
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    ringed: Boolean = false,
    option: @Composable (index: Int, color: Color, chosen: Boolean) -> Unit
) {
    val position = animateFloatAsState(selected.toFloat(), tween(SLIDE_MS, easing = SlideEasing), label = "pillThumb")
    val accent = NuvioTheme.colors.Secondary
    val thumb = animateColorAsState(
        if (focused) accent else accent.copy(alpha = 0.45f).compositeOver(ThumbBase),
        tween(SLIDE_MS),
        label = "pillThumbColor"
    )
    // Left on the remote is always the option to the left.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier
                .width(width)
                .height(height)
                .drawBehind {
                    val line = 1.dp.toPx()
                    val inset = 2.dp.toPx()
                    if (ringed) {
                        val ring = 1.5.dp.toPx()
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(-ring / 2f, -ring / 2f),
                            size = Size(size.width + ring, size.height + ring),
                            cornerRadius = CornerRadius((size.height + ring) / 2f),
                            style = Stroke(ring)
                        )
                    }
                    drawRoundRect(Color.White.copy(alpha = 0.05f), cornerRadius = CornerRadius(size.height / 2f))
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.25f),
                        topLeft = Offset(line / 2f, line / 2f),
                        size = Size(size.width - line, size.height - line),
                        cornerRadius = CornerRadius((size.height - line) / 2f),
                        style = Stroke(line)
                    )
                    val step = (size.width - 2f * inset) / count
                    val thumbHeight = size.height - 2f * inset
                    drawRoundRect(
                        color = thumb.value,
                        topLeft = Offset(inset + step * position.value, inset),
                        size = Size(step, thumbHeight),
                        cornerRadius = CornerRadius(thumbHeight / 2f)
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(count) { index ->
                val chosen = index == selected
                val color by animateColorAsState(
                    targetValue = when {
                        chosen && focused -> NuvioTheme.colors.OnSecondary
                        chosen -> Color.White.copy(alpha = 0.88f)
                        else -> Color.White.copy(alpha = 0.6f)
                    },
                    animationSpec = tween(SLIDE_MS),
                    label = "pillOption"
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    option(index, color, chosen)
                }
            }
        }
    }
}
