package com.nuvio.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * On / off in the look of [SlidingPill]: a thin outline with a knob that slides over, filled with
 * the theme's colour when on. It only shows the state; the row it stands in takes focus and OK.
 */
@Composable
internal fun SlidingSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = NuvioTheme.colors.Secondary,
    onAccent: Color = NuvioTheme.colors.OnSecondary
) {
    val on = animateFloatAsState(if (checked) 1f else 0f, tween(SLIDE_MS, easing = SlideEasing), label = "switchKnob")
    val knob = animateColorAsState(
        if (checked) onAccent else Color.White.copy(alpha = 0.7f), tween(SLIDE_MS), label = "switchKnobColor"
    )
    Spacer(
        modifier
            .size(width = 46.dp, height = 24.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .drawBehind {
                val line = 1.dp.toPx()
                drawRoundRect(
                    lerp(Color.White.copy(alpha = 0.05f), accent, on.value),
                    cornerRadius = CornerRadius(size.height / 2f)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.3f),
                    topLeft = Offset(line / 2f, line / 2f),
                    size = Size(size.width - line, size.height - line),
                    cornerRadius = CornerRadius((size.height - line) / 2f),
                    style = Stroke(line)
                )
                val radius = size.height / 2f - 3.dp.toPx()
                val travel = size.width - size.height
                val x = size.height / 2f + travel * on.value
                drawCircle(
                    color = knob.value,
                    radius = radius,
                    center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x else x, size.height / 2f)
                )
            }
    )
}
