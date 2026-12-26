package com.nuvio.tv.ui.components

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.coroutineScope
import com.nuvio.tv.ui.theme.PosterAccentController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.ui.screens.home.WIDE_HERO_BOTTOM_FADE_END
import com.nuvio.tv.ui.screens.home.WIDE_HERO_BOTTOM_FADE_START
import com.nuvio.tv.ui.screens.home.WIDE_HERO_SIDE_FADE_END
import com.nuvio.tv.ui.screens.home.smoothFadeStops
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.UiEffects

private const val HERO_GROW_MS = 270
/** The details page covers the home screen this fast, while the picture has hardly moved yet. */
const val HERO_GROW_COVER_MS = 100
private const val ARMED_FOR_MS = 2_000L

/**
 * Opening a title from the wide hero: the hero's picture grows from its place to the full screen.
 * The hero publishes where its picture is, the click arms the move, the details page plays it.
 */
object HeroGrow {
    class Source(
        val url: String,
        val bounds: Rect,
        val widthPx: Int,
        val heightPx: Int,
        /** False while a trailer covers the picture or a row has pushed the hero away. */
        val isShown: () -> Boolean
    )

    private var source: Source? = null
    private var sourceOwner: Any? = null
    private var armed: Source? = null
    private var armedAtMs = 0L

    fun publish(owner: Any, value: Source?) {
        if (value == null && sourceOwner !== owner) return
        source = value
        sourceOwner = if (value == null) null else owner
    }

    fun arm(url: String?) {
        armed = source?.takeIf {
            it.url == url && it.isShown() && UiEffects.heroGrow.value &&
                UiEffects.pageTransitions.value && !UiEffects.lightMode.value
        }
        armedAtMs = SystemClock.elapsedRealtime()
    }

    fun armedFor(url: String?): Source? =
        armed?.takeIf { it.url == url && SystemClock.elapsedRealtime() - armedAtMs < ARMED_FOR_MS }
}

/**
 * One details page opened by growing the hero's picture. The picture lies under the page's content
 * until the content's own backdrop has loaded and takes over.
 */
@Stable
class HeroGrowState(internal val source: HeroGrow.Source?) {
    internal val progress = Animatable(if (source != null) 0f else 1f)
    private val content = Animatable(if (source != null) 0f else 1f)
    private val backdrop = Animatable(if (source != null) 0f else 1f)

    /**
     * The page's content is built, and its new data taken in, only once the picture has arrived:
     * each costs a slow frame, which nobody sees on a picture that stands still.
     */
    var holdsContent by mutableStateOf(source != null)
        internal set
    var isMoving by mutableStateOf(source != null)
        internal set
    /** The grown picture is still the one on screen. */
    var isActive by mutableStateOf(source != null)
        private set

    /** Logo, facts, buttons and rows. */
    val contentAlpha: Float get() = content.value
    /** The content's own backdrop, shade and accent light. */
    val backdropAlpha: Float get() = backdrop.value

    private var backdropReady by mutableStateOf(false)
    private var sameArt = false

    fun onBackdropReady(sameArt: Boolean) {
        this.sameArt = sameArt
        backdropReady = true
    }

    /** Runs once the content is on the page: shows it, then hands the picture over to its backdrop. */
    suspend fun handOver() {
        if (!isActive) return
        coroutineScope {
            launch {
                snapshotFlow { isMoving }.first { !it }
                content.animateTo(1f, tween(durationMillis = CONTENT_FADE_MS))
            }
            withTimeoutOrNull(BACKDROP_WAIT_MS) { snapshotFlow { backdropReady }.first { it } }
            snapshotFlow { !isMoving }.first { it }
            // Both draw the same picture with the same shade, so nothing is seen to change.
            if (sameArt) backdrop.snapTo(1f) else backdrop.animateTo(1f, tween(durationMillis = OTHER_ART_FADE_MS))
        }
        isActive = false
    }
}

@Composable
fun rememberHeroGrowState(heroBackdropUrl: String?): HeroGrowState {
    val state = remember { HeroGrowState(HeroGrow.armedFor(heroBackdropUrl)) }
    LaunchedEffect(state) {
        if (!state.isMoving) return@LaunchedEffect
        // The clock starts once the page's first, slow frames are over.
        var last = withFrameNanos { it }
        for (frame in 1..SLOW_FRAMES_MAX) {
            val now = withFrameNanos { it }
            if (now - last < SLOW_FRAME_NS) break
            last = now
        }
        state.progress.animateTo(1f, tween(durationMillis = HERO_GROW_MS, easing = FastOutSlowInEasing))
        state.isMoving = false
        state.holdsContent = false
    }
    return state
}

/**
 * The hero's picture on its way to the full screen. The shades lie over it in screen space: they
 * start as the hero's and stay wide, so the picture's edges are never seen. The side one ends as the
 * details page's own ([sideAlphaAt]); the page has none below, so that one gets narrower until
 * nothing is left when the picture covers the screen.
 */
@Composable
fun HeroGrowPicture(
    state: HeroGrowState,
    sideAlphaAt: (Float) -> Float,
    sideFadeEnd: Float,
    modifier: Modifier = Modifier
) {
    val source = state.source ?: return
    val background = NuvioTheme.colors.Background
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    // The first is asked for at the hero's own size, so it comes straight from memory; the second at
    // the size the page itself uses.
    val requests = remember(source, configuration, density) {
        val fullWidth = with(density) { configuration.screenWidthDp.dp.roundToPx() }
        val fullHeight = with(density) { configuration.screenHeightDp.dp.roundToPx() }
        listOf(source.widthPx to source.heightPx, fullWidth to fullHeight).map { (width, height) ->
            ImageRequest.Builder(context)
                .data(source.url)
                .crossfade(false)
                .size(width = width, height = height)
                .build()
        }
    }
    val bottomStops = remember(background) { smoothFadeStops(background, fadeOut = false) }
    AccentHold()
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val left = 1f - state.progress.value
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = lerp(1f, source.bounds.width / size.width, left)
                    scaleY = lerp(1f, source.bounds.height / size.height, left)
                    translationX = source.bounds.left * left
                    translationY = source.bounds.top * left
                }
        ) {
            var fullSizeShown by remember { mutableStateOf(false) }
            requests.forEachIndexed { index, request ->
                // Under the full size one it would only cost drawing time.
                if (index == 0 && fullSizeShown) return@forEachIndexed
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    onSuccess = { if (index == 1) fullSizeShown = true },
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = state.progress.value
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val pictureWidth = lerp(source.bounds.width, size.width, progress)
                    val pictureHeight = lerp(source.bounds.height, size.height, progress)
                    // Distance of the picture's faded edge from the screen's.
                    val inset = lerp(
                        if (rtl) size.width - source.bounds.right else source.bounds.left,
                        0f,
                        progress
                    )
                    val fadeEnd = inset + pictureWidth * lerp(WIDE_HERO_SIDE_FADE_END, sideFadeEnd, progress)
                    val sideStops = Array(SIDE_STEPS + 1) { step ->
                        val t = step / SIDE_STEPS.toFloat()
                        val hero = 1f - t * t * (3f - 2f * t)
                        t to background.copy(alpha = lerp(hero, sideAlphaAt(t), progress).coerceIn(0f, 1f))
                    }
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = sideStops,
                            startX = if (rtl) size.width - inset else inset,
                            endX = if (rtl) size.width - fadeEnd else fadeEnd
                        ),
                        topLeft = Offset(if (rtl) size.width - fadeEnd else 0f, 0f),
                        size = Size(fadeEnd, size.height)
                    )
                    if (progress < 1f) {
                        val top = lerp(source.bounds.top, 0f, progress)
                        val start = top + pictureHeight * lerp(WIDE_HERO_BOTTOM_FADE_START, 1f, progress)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = bottomStops,
                                startY = start,
                                endY = top + pictureHeight * lerp(WIDE_HERO_BOTTOM_FADE_END, 1f, progress)
                            ),
                            topLeft = Offset(0f, start),
                            size = Size(size.width, (size.height - start).coerceAtLeast(0f))
                        )
                    }
                }
        )
        // The home screen's light stays on and settles to the details page's strength.
        AmbientAccentGlow(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = lerp(1f, DETAIL_GLOW_INTENSITY, state.progress.value)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        )
    }
}

/** Keeps the accent colour of the moment between the home screen's leaving and the page's own. */
@Composable
private fun AccentHold() {
    val owner = remember { Any() }
    DisposableEffect(owner) {
        val colors = PosterAccentController.accent.value
        PosterAccentController.register(owner)
        PosterAccentController.update(owner, colors)
        onDispose { PosterAccentController.release(owner) }
    }
}

/** Strength of the accent light on the details page; the home screen's is 1. */
const val DETAIL_GLOW_INTENSITY = 0.8f
private const val SLOW_FRAMES_MAX = 6
private const val SLOW_FRAME_NS = 60_000_000L
private const val CONTENT_FADE_MS = 100
private const val OTHER_ART_FADE_MS = 200
private const val BACKDROP_WAIT_MS = 2_000L
private const val SIDE_STEPS = 16
