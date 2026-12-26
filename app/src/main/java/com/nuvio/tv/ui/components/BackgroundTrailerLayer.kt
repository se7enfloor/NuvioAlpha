package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.nuvio.tv.core.player.BackgroundTrailerController
import com.nuvio.tv.core.player.BackgroundTrailerRequest
import com.nuvio.tv.core.player.HERO_LETTERBOX_MAX_ZOOM
import com.nuvio.tv.core.player.MAX_BACKGROUND_TRAILER_ZOOM
import com.nuvio.tv.ui.screens.home.HOME_HERO_TRAILER_OWNER
import com.nuvio.tv.ui.screens.home.WIDE_HERO_BOTTOM_FADE_END
import com.nuvio.tv.ui.screens.home.WIDE_HERO_BOTTOM_FADE_START
import com.nuvio.tv.ui.screens.home.WIDE_HERO_SIDE_FADE_END
import com.nuvio.tv.ui.screens.home.smoothFadeStops
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import kotlin.math.max

private const val BOUNDS_ANIMATION_MS = 450
/** From the hero to the full screen of a details page: about as fast as the picture grows there. */
private const val GROW_TO_FULL_MS = 340

@Composable
fun BackgroundTrailerLayer(
    controller: BackgroundTrailerController,
    modifier: Modifier = Modifier
) {
    val request = controller.activeRequest ?: return
    val latestRequest by rememberUpdatedState(request)
    var layerRect by remember { mutableStateOf<Rect?>(null) }
    var fromRect by remember { mutableStateOf<Rect?>(null) }
    var toRect by remember { mutableStateOf<Rect?>(null) }
    var fromZoom by remember { mutableStateOf(1f) }
    var toZoom by remember { mutableStateOf(1f) }
    val progress = remember { Animatable(1f) }
    var shownVideoUrl by remember { mutableStateOf<String?>(null) }

    DisposableEffect(controller) {
        onDispose { controller.clearRendered() }
    }

    LaunchedEffect(request.videoUrl, request.bounds, request.overscanZoom, layerRect) {
        val full = layerRect ?: return@LaunchedEffect
        val targetRect = request.bounds ?: full
        val targetZoom = request.overscanZoom
        val currentTo = toRect
        if (currentTo == null || shownVideoUrl != request.videoUrl) {
            shownVideoUrl = request.videoUrl
            fromRect = targetRect
            toRect = targetRect
            fromZoom = targetZoom
            toZoom = targetZoom
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (currentTo == targetRect && toZoom == targetZoom) return@LaunchedEffect
        fromRect = lerpRect(fromRect ?: currentTo, currentTo, progress.value)
        fromZoom = lerp(fromZoom, toZoom, progress.value)
        toRect = targetRect
        toZoom = targetZoom
        progress.snapTo(0f)
        val duration = if (targetRect == full) GROW_TO_FULL_MS else BOUNDS_ANIMATION_MS
        progress.animateTo(1f, tween(durationMillis = duration, easing = FastOutSlowInEasing))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                val rect = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
                if (layerRect != rect) layerRect = rect
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val full = layerRect
                    val start = fromRect
                    val end = toRect
                    if (full != null && start != null && end != null) {
                        val rect = lerpRect(start, end, progress.value)
                        clip = true
                        shape = LayerRectShape(rect.translate(-full.left, -full.top))
                    } else {
                        clip = false
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val full = layerRect
                        val start = fromRect
                        val end = toRect
                        if (full != null && start != null && end != null && full.width > 0f && full.height > 0f) {
                            val rect = lerpRect(start, end, progress.value)
                            val cover = max(rect.width / full.width, rect.height / full.height)
                            val scale = cover * lerp(fromZoom, toZoom, progress.value)
                            scaleX = scale
                            scaleY = scale
                            translationX = rect.center.x - full.center.x
                            translationY = rect.center.y - full.center.y
                        }
                    }
            ) {
                TrailerPlayer(
                    trailerUrl = request.videoUrl,
                    trailerAudioUrl = request.audioUrl,
                    isPlaying = request.isPlaying,
                    isPaused = request.isPaused,
                    onEnded = { latestRequest.onEnded() },
                    onError = { latestRequest.onEnded() },
                    onFirstFrameRendered = {
                        controller.markRendered(latestRequest.videoUrl)
                        latestRequest.onFirstFrameRendered()
                    },
                    muted = request.muted,
                    seekRequestToken = request.seekRequestToken,
                    seekDeltaMs = request.seekDeltaMs,
                    onProgressChanged = { position, duration -> latestRequest.onProgressChanged(position, duration) },
                    onRemoteKey = { keyCode, action, repeatCount -> latestRequest.onRemoteKey(keyCode, action, repeatCount) },
                    cropToFill = request.cropToFill,
                    autoCropLetterbox = request.autoCropLetterbox,
                    detectLetterbox = true,
                    liftMaxZoom = if (request.liftLetterbox) HERO_LETTERBOX_MAX_ZOOM else null,
                    outerZoom = request.overscanZoom,
                    maxFillZoom = if (request.autoCropLetterbox) MAX_BACKGROUND_TRAILER_ZOOM else Float.POSITIVE_INFINITY,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = latestRequest.alpha()
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                )
            }
        }
        // The hero's trailer goes on into a details page: its edges need a shade of their own, from the
        // press of OK on, as the trailer waits in its place while the page is being built.
        val handedOver = controller.isPinned(HOME_HERO_TRAILER_OWNER) || controller.activeOwner != HOME_HERO_TRAILER_OWNER
        if (handedOver) {
            GrowingEdgeShade(
                rect = {
                    val full = layerRect
                    val start = fromRect
                    val end = toRect
                    if (full != null && start != null && end != null) {
                        lerpRect(start, end, progress.value).translate(-full.left, -full.top)
                    } else {
                        null
                    }
                },
                // Still in the hero's place until the full screen is its target.
                progress = { if (toRect == layerRect) progress.value else 0f }
            )
        }
    }
}

/**
 * Hides the start and bottom edges of the hero's trailer while it grows to the full screen. The
 * hero's own shades leave with the home screen, so these take over from them: opaque at the moving
 * edges, and narrower until nothing is left when the edges reach the screen's.
 */
@Composable
private fun GrowingEdgeShade(rect: () -> Rect?, progress: () -> Float) {
    val background = NuvioTheme.colors.Background
    val sideStops = remember(background) { smoothFadeStops(background, fadeOut = true) }
    val bottomStops = remember(background) { smoothFadeStops(background, fadeOut = false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val video = rect() ?: return@drawBehind
                val grown = progress()
                if (grown >= 1f) return@drawBehind
                val rtl = layoutDirection == LayoutDirection.Rtl
                val inset = if (rtl) size.width - video.right else video.left
                val sideEnd = inset + video.width * WIDE_HERO_SIDE_FADE_END * (1f - grown)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colorStops = sideStops,
                        startX = if (rtl) size.width - inset else inset,
                        endX = if (rtl) size.width - sideEnd else sideEnd
                    ),
                    topLeft = Offset(if (rtl) size.width - sideEnd else 0f, 0f),
                    size = Size(sideEnd, size.height)
                )
                val bottomStart = video.top + video.height * lerp(WIDE_HERO_BOTTOM_FADE_START, 1f, grown)
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = bottomStops,
                        startY = bottomStart,
                        endY = video.top + video.height * lerp(WIDE_HERO_BOTTOM_FADE_END, 1f, grown)
                    ),
                    topLeft = Offset(0f, bottomStart),
                    size = Size(size.width, (size.height - bottomStart).coerceAtLeast(0f))
                )
            }
    )
}

@Composable
fun BackgroundTrailerRequestEffect(
    controller: BackgroundTrailerController,
    owner: String,
    request: BackgroundTrailerRequest?
) {
    SideEffect { controller.update(owner, request) }
    DisposableEffect(controller, owner) {
        onDispose { controller.release(owner) }
    }
}

private fun lerpRect(start: Rect, stop: Rect, fraction: Float): Rect = Rect(
    offset = Offset(lerp(start.left, stop.left, fraction), lerp(start.top, stop.top, fraction)),
    size = Size(lerp(start.width, stop.width, fraction), lerp(start.height, stop.height, fraction))
)

private class LayerRectShape(private val rect: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(rect)
}
