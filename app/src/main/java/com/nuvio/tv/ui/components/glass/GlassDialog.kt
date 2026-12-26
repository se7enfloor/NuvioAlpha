package com.nuvio.tv.ui.components.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonBorder
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ButtonScale
import androidx.tv.material3.ButtonShape
import androidx.tv.material3.CardBorder
import androidx.tv.material3.CardColors
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.CardScale
import androidx.tv.material3.CardShape
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.GlassTone
import com.nuvio.tv.ui.theme.LocalNuvioColors
import com.nuvio.tv.ui.theme.LocalNuvioExtendedColors
import com.nuvio.tv.ui.theme.LocalNuvioFocusRingStyle
import com.nuvio.tv.ui.theme.NuvioFocusRingStyle
import com.nuvio.tv.ui.theme.NuvioTheme

/** True for everything drawn inside a glass window; the wrappers below read it. */
val LocalOnGlass = staticCompositionLocalOf { false }

/** How dark the page behind a window gets. In the player it is lighter, so the video stays visible. */
internal const val GLASS_DIM = 0.55f
internal const val GLASS_DIM_PLAYER = 0.25f

internal val GlassShape = RoundedCornerShape(20.dp)

/** Gap between the player's side windows and the edges of the screen. */
internal val GlassPanelInset = 16.dp
internal val OverlayGlass = Color(0xFF16171B)

/** The glass picked in Settings > Appearance > Settings style. Mirrored here by MainActivity. */
internal object GlassTones {
    var current by mutableStateOf(GlassTone.DARK)
}

/** The lighter grey of the two see-through tones. */
private val OverlayGlassGrey = Color(0xFF25272E)

private fun glassBrush(base: Color, accent: Color, tint: Float, top: Float, bottom: Float): Brush =
    Brush.verticalGradient(
        listOf(
            androidx.compose.ui.graphics.lerp(base, accent, tint).copy(alpha = top),
            base.copy(alpha = bottom)
        )
    )

/** Fill of a window in the picked tone, with a hint of the accent at the top. */
internal fun overlayGlassBrush(tone: GlassTone, accent: Color): Brush = when (tone) {
    GlassTone.DARK -> glassBrush(OverlayGlass, accent, 0.07f, 0.90f, 0.92f)
    GlassTone.MEDIUM -> glassBrush(OverlayGlassGrey, accent, 0.06f, 0.80f, 0.80f)
    GlassTone.LIGHT -> glassBrush(OverlayGlassGrey, accent, 0.06f, 0.70f, 0.70f)
}

/**
 * Fill of the player's round buttons in the picked tone. They sit on the controls' bottom gradient,
 * which already hides about 60% of the video there, so they are thinner than the windows: this way
 * about as much of the video shows through them as through the info panel.
 */
internal fun playerButtonGlass(tone: GlassTone): Color = when (tone) {
    GlassTone.DARK -> OverlayGlass.copy(alpha = 0.77f)
    GlassTone.MEDIUM -> OverlayGlassGrey.copy(alpha = 0.50f)
    GlassTone.LIGHT -> OverlayGlassGrey.copy(alpha = 0.34f)
}

/** The same tones over real blur (side menu, Android 12 and newer): thinner, or the blur would not show. */
internal fun blurredGlassBrush(tone: GlassTone, accent: Color): Brush = when (tone) {
    GlassTone.DARK -> glassBrush(OverlayGlass, accent, 0.07f, 0.72f, 0.72f)
    GlassTone.MEDIUM -> glassBrush(OverlayGlassGrey, accent, 0.06f, 0.58f, 0.58f)
    GlassTone.LIGHT -> glassBrush(OverlayGlassGrey, accent, 0.06f, 0.48f, 0.48f)
}

/** The glass of the poster's long-press window, shared by every window of the app. */
internal fun Modifier.overlayGlass(shape: RoundedCornerShape, accent: Color): Modifier = this
    .clip(shape)
    .background(overlayGlassBrush(GlassTones.current, accent), shape)
    .border(1.dp, Color.White.copy(alpha = 0.10f), shape)

/**
 * Theme for the content of a glass window: rows and fields are faint white washes, focus is a thin
 * accent outline over a faint accent wash. Existing rows take it through the theme colours.
 */
@Composable
fun GlassDialogTheme(content: @Composable () -> Unit) {
    val colors = NuvioTheme.colors.onGlass
    val ring = remember(colors) { NuvioFocusRingStyle(colors.accentRingPalette) }
    val extended = NuvioTheme.extendedColors
    CompositionLocalProvider(
        LocalOnGlass provides true,
        LocalNuvioColors provides colors,
        LocalNuvioFocusRingStyle provides ring,
        LocalNuvioExtendedColors provides extended.copy(
            backgroundElevated = colors.BackgroundElevated,
            backgroundCard = colors.BackgroundCard,
            focusBackground = colors.FocusBackground
        )
    ) {
        // tv Buttons without colours of their own fill focus with onSurface.
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                onSurface = colors.FocusBackground,
                inverseOnSurface = colors.TextPrimary,
                surfaceVariant = colors.SurfaceVariant
            ),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content
        )
    }
}

/** Sets how dark the page behind the current dialog window is. */
@Composable
internal fun GlassWindowDim(amount: Float = GLASS_DIM) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(amount) }
}

/** The surface of a window that does not go through NuvioDialog. Call it inside a Dialog. */
@Composable
internal fun GlassDialogSurface(
    modifier: Modifier = Modifier,
    dim: Float = GLASS_DIM,
    content: @Composable BoxScope.() -> Unit
) {
    GlassWindowDim(dim)
    Box(modifier.overlayGlass(GlassShape, NuvioTheme.colors.Secondary)) {
        GlassDialogTheme { content() }
    }
}

@Composable
private fun glassFocusBorder() = Border(BorderStroke(1.5.dp, NuvioTheme.colors.Secondary))

/** tv Button that takes the glass focus outline inside a window and is unchanged elsewhere. */
@Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    scale: ButtonScale = if (LocalOnGlass.current) ButtonDefaults.scale(focusedScale = 1f) else ButtonDefaults.scale(),
    shape: ButtonShape = ButtonDefaults.shape(),
    colors: ButtonColors = ButtonDefaults.colors(),
    border: ButtonBorder = if (LocalOnGlass.current) {
        ButtonDefaults.border(focusedBorder = glassFocusBorder())
    } else {
        ButtonDefaults.border()
    },
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) = androidx.tv.material3.Button(
    onClick = onClick,
    modifier = modifier,
    onLongClick = onLongClick,
    enabled = enabled,
    scale = scale,
    shape = shape,
    colors = colors,
    border = border,
    contentPadding = contentPadding,
    content = content
)

/** tv Card that takes the glass focus outline inside a window and is unchanged elsewhere. */
@Composable
internal fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: CardShape = CardDefaults.shape(),
    colors: CardColors = CardDefaults.colors(),
    scale: CardScale = if (LocalOnGlass.current) CardDefaults.scale(focusedScale = 1f) else CardDefaults.scale(),
    border: CardBorder = if (LocalOnGlass.current) {
        CardDefaults.border(focusedBorder = glassFocusBorder())
    } else {
        CardDefaults.border()
    },
    content: @Composable ColumnScope.() -> Unit
) = androidx.tv.material3.Card(
    onClick = onClick,
    modifier = modifier,
    onLongClick = onLongClick,
    shape = shape,
    colors = colors,
    scale = scale,
    border = border,
    content = content
)

/** One action of a menu window: icon, then its name. */
@Composable
internal fun GlassMenuRow(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = QuickRow(
    label = label,
    enabled = enabled,
    onClick = onClick,
    accent = NuvioTheme.colors.Secondary,
    modifier = modifier,
    leading = icon?.let {
        {
            Icon(
                imageVector = it,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
)

/** A transparent row; focus is a thin accent outline over a faint accent wash. */
@Composable
internal fun QuickRow(
    label: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    /** Fill of the selected row, and the text colour on it. */
    selectedFill: Color = NuvioTheme.colors.Secondary,
    onSelected: Color = NuvioTheme.colors.OnSecondary,
    onClick: () -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    /** [PillRowEnd] when [trailing] is a pill, so that it follows the row's own rounding. */
    endPadding: Dp = 12.dp,
    /** False while something inside the row shows the focus instead of the row. */
    showsFocus: Boolean = true,
    /** Drawn at the end of the row, in the row's text colour. */
    trailing: (@Composable (color: Color, focused: Boolean) -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    val textColor = when {
        selected -> onSelected
        else -> Color.White
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) selectedFill else Color.Transparent,
            focusedContainerColor = when {
                selected -> selectedFill
                showsFocus -> accent.copy(alpha = 0.16f)
                else -> Color.Transparent
            },
            pressedContainerColor = if (showsFocus) accent.copy(alpha = 0.24f) else Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = textColor,
            focusedContentColor = textColor,
            pressedContentColor = textColor
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = if (showsFocus) Border(BorderStroke(1.5.dp, accent), shape = shape) else Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = endPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = label,
                color = textColor.copy(alpha = if (enabled) 1f else 0.5f),
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (trailing != null) Modifier.weight(1f) else Modifier
            )
            trailing?.invoke(textColor, focused)
        }
    }
}
