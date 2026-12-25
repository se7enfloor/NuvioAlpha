package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.glass.QuickRow
import com.nuvio.tv.ui.components.glass.overlayGlass
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.formatHeroRuntime

/**
 * Where the card that was long-pressed sits on screen, so the quick look can grow out of it
 * (Nuvio Legacy) instead of opening a dialog in the middle of the page.
 */
object PosterAnchor {
    @Volatile private var bounds: Rect? = null
    @Volatile private var capturedAt = 0L

    fun capture(coordinates: LayoutCoordinates?) {
        bounds = coordinates?.takeIf { it.isAttached }?.boundsInWindow()
        capturedAt = android.os.SystemClock.uptimeMillis()
    }

    /** The card long-pressed within [maxAgeMs]: older is someone else's card, not this menu's. */
    fun recent(maxAgeMs: Long): Rect? =
        bounds?.takeIf { android.os.SystemClock.uptimeMillis() - capturedAt <= maxAgeMs }
}

@Stable
data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/** Fills the whole window, so the content can be placed in window coordinates. */
internal object FullWindowPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = IntOffset.Zero
}


/**
 * The OK still held from the long press must not click the first row when it is released:
 * select keys are swallowed until a fresh press starts inside the overlay.
 */
internal fun Modifier.swallowHeldSelect(ready: Array<Boolean>): Modifier = this.onPreviewKeyEvent { event ->
    val native = event.nativeKeyEvent
    val select = native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
        native.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
        native.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
        native.keyCode == android.view.KeyEvent.KEYCODE_MENU
    if (!select) return@onPreviewKeyEvent false
    if (native.action == android.view.KeyEvent.ACTION_DOWN && native.repeatCount == 0) ready[0] = true
    !ready[0]
}

/**
 * Long press on a poster: the poster turns into a landscape info card in place, with the
 * actions beside it and the page dimmed behind. [meta] null shows the menu alone (rows
 * whose cards are not titles, such as collection folders).
 */
@Composable
fun PosterQuickLook(
    title: String,
    meta: MetaPreview?,
    actions: List<QuickAction>,
    onDismiss: () -> Unit
) {
    val anchor = remember { PosterAnchor.recent(maxAgeMs = 2_000L) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    val accent = NuvioTheme.colors.Secondary
    val density = LocalDensity.current
    val gap = with(density) { 10.dp.roundToPx() }
    val margin = with(density) { 16.dp.roundToPx() }
    val cardWidth = with(density) { 250.dp.roundToPx() }
    val menuWidth = with(density) { 252.dp.roundToPx() }
    val lift = with(density) { 14.dp.roundToPx() }
    // Where the card was placed: the layer below grows it out of the poster's own rectangle.
    val placedCard = remember { arrayOf(IntRect.Zero) }

    com.nuvio.tv.ui.components.OpenWindows.Track()
    Popup(
        popupPositionProvider = FullWindowPosition,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        val selectReady = remember { arrayOf(false) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .swallowHeldSelect(selectReady)
                .background(Color.Black.copy(alpha = 0.55f))
        ) {
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    if (meta != null) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                val p = progress.value
                                val placed = placedCard[0]
                                val from = anchor
                                if (from != null && placed.width > 0 && placed.height > 0) {
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = lerp(from.width / placed.width, 1f, p)
                                    scaleY = lerp(from.height / placed.height, 1f, p)
                                    translationX = lerp(from.left - placed.left, 0f, p)
                                    translationY = lerp(from.top - placed.top, 0f, p)
                                }
                            }
                        ) {
                            QuickLookInfoCard(
                                meta = meta,
                                contentAlpha = { ((progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                                accent = accent
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.graphicsLayer {
                            val p = ((progress.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
                            alpha = p
                            translationX = (1f - p) * -24f
                        }
                    ) {
                        QuickMenu(
                            title = title,
                            actions = actions,
                            firstFocus = firstFocus,
                            accent = accent
                        )
                    }
                }
            ) { measurables, constraints ->
                val screenW = constraints.maxWidth
                val screenH = constraints.maxHeight
                val cardMeasurable = if (meta != null) measurables[0] else null
                val menuMeasurable = measurables.last()
                val card = cardMeasurable?.measure(Constraints.fixedWidth(cardWidth).copy(maxHeight = screenH - margin * 2))
                val menu = menuMeasurable.measure(Constraints(maxWidth = menuWidth, maxHeight = screenH - margin * 2))
                val a = anchor ?: Rect(
                    (screenW / 2 - cardWidth / 2).toFloat(), (screenH / 3).toFloat(),
                    (screenW / 2).toFloat(), (screenH / 2).toFloat()
                )
                layout(screenW, screenH) {
                    var menuX: Int
                    var menuY: Int
                    if (card != null) {
                        val cx = a.left.toInt().coerceIn(margin, (screenW - card.width - margin).coerceAtLeast(margin))
                        val cy = (a.top.toInt() - lift).coerceIn(margin, (screenH - card.height - margin).coerceAtLeast(margin))
                        placedCard[0] = IntRect(cx, cy, cx + card.width, cy + card.height)
                        card.place(cx, cy)
                        menuX = cx + card.width + gap
                        if (menuX + menu.width > screenW - margin) menuX = cx - gap - menu.width
                        menuY = cy
                    } else {
                        menuX = (a.right.toInt() + gap)
                        if (menuX + menu.width > screenW - margin) menuX = a.left.toInt() - gap - menu.width
                        menuY = a.top.toInt()
                    }
                    menuX = menuX.coerceIn(margin, (screenW - menu.width - margin).coerceAtLeast(margin))
                    menuY = menuY.coerceIn(margin, (screenH - menu.height - margin).coerceAtLeast(margin))
                    menu.place(menuX, menuY)
                }
            }
        }
    }
}

@Composable
private fun QuickLookInfoCard(
    meta: MetaPreview,
    contentAlpha: () -> Float,
    accent: Color
) {
    val shape = RoundedCornerShape(20.dp)
    val image = meta.background ?: meta.landscapePoster ?: meta.backdropUrl ?: meta.poster
    val typeText = if (meta.type == ContentType.SERIES) stringResource(R.string.type_series) else stringResource(R.string.type_movie)
    val year = extractYearText(meta.type, meta.releaseInfo, meta.released, showFullDate = false)
    val runtime = formatHeroRuntime(meta.runtime)
    val metaLine = listOfNotNull(typeText, year, runtime).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .overlayGlass(shape, accent)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF22242A))
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f)))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .graphicsLayer { alpha = contentAlpha() }
            ) {
                if (!meta.logo.isNullOrBlank()) {
                    AsyncImage(
                        model = meta.logo,
                        contentDescription = meta.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                        modifier = Modifier
                            .height(40.dp)
                            .widthIn(max = 180.dp)
                    )
                } else {
                    Text(
                        text = meta.name,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)
                .graphicsLayer { alpha = contentAlpha() },
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = metaLine,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!meta.ageRating.isNullOrBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = meta.ageRating,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
            if (meta.genres.isNotEmpty()) {
                Text(
                    text = meta.genres.take(3).joinToString(" · "),
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!meta.description.isNullOrBlank()) {
                Text(
                    text = meta.description,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickMenu(
    title: String,
    actions: List<QuickAction>,
    firstFocus: FocusRequester,
    accent: Color
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .width(252.dp)
            .overlayGlass(shape, accent)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 6.dp)
        )
        actions.forEachIndexed { index, action ->
            QuickRow(
                label = action.label,
                enabled = action.enabled,
                onClick = action.onClick,
                accent = accent,
                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                leading = {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

internal object QuickIcons {
    val Save = Icons.Default.BookmarkBorder
    val Saved = Icons.Default.Bookmark
    val Watched = Icons.Default.Visibility
    val Unwatched = Icons.Default.VisibilityOff
    val RowStyle = Icons.Default.ViewAgenda
    val CardSize = Icons.Default.PhotoSizeSelectLarge
    val Lists = Icons.AutoMirrored.Filled.PlaylistAdd
}
