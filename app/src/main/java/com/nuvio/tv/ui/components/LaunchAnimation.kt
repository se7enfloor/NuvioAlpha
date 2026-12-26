package com.nuvio.tv.ui.components

import android.graphics.PixelFormat
import android.os.Build
import android.view.SurfaceView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentBrush
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val IconSize = 288.dp
// NuvioTV fork: 95% of upstream's 220 dp. The Alpha splash logos are drawn that much smaller in their files, because
// Android cuts the splash icon to a circle and the tip of the alpha stuck out of it.
private val OpeningSize = 209.dp
private val WordmarkSize = 352.dp
private val SpinnerOffset = 96.dp
private const val OPENING_HOLD_MS = 350L
private const val WORDMARK_REVEAL = 0.42f

private const val NEON_FIRST_FRAME_LIMIT_MS = 6_000L
private const val NEON_WINDOW_LIMIT_MS = 2_500L

internal class LaunchAnimationState(
    @param:RawRes val resource: Int,
    @param:DrawableRes val icon: Int,
    /** NuvioTV fork: the neon launch, when it is chosen in settings. */
    val neon: NeonLaunchPlayer? = null,
    val sound: LaunchSound? = null
) {
    val windowEntered = CompletableDeferred<Unit>()
    var playing by mutableStateOf(true)
    /** The neon launch fades itself out; the splash overlay waits for it. */
    var neonLeaving by mutableStateOf(neon != null)

    /** For the usual animation. It also stands in for a neon launch that failed, whose sound would not fit it. */
    fun startLogoSound() {
        if (neon == null) sound?.start()
    }
}

/**
 * The launch splash. Once its surface shows the first frame, [LaunchAnimationPlayer] draws everything,
 * including the loading spinner and the fade-out when [fadingOut] turns true. The Compose icon and
 * spinner below are only visible before that, or if the animation fails to load.
 */
@Composable
internal fun LaunchAnimation(state: LaunchAnimationState, fadingOut: Boolean, modifier: Modifier = Modifier) {
    // If the neon launch cannot be shown, the usual animation takes over below.
    if (state.neon != null && state.neonLeaving) {
        NeonLaunchAnimation(state, state.neon, fadingOut, modifier)
        return
    }
    val appContext = LocalContext.current.applicationContext
    val surfaceSupported by produceState<Boolean?>(null) {
        value = withContext(Dispatchers.Default) { LaunchAnimationGpu.surfaceSupported(appContext) }
    }
    when (surfaceSupported) {
        true -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            SurfaceLaunchAnimation(state, fadingOut, modifier)
        } else {
            WindowLaunchAnimation(state, modifier)
        }
        false -> WindowLaunchAnimation(state, modifier)
        null -> Box(
            modifier = modifier.fillMaxSize().background(colorResource(R.color.splash_background)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = stringResource(R.string.cd_nuvio_logo),
                modifier = Modifier.size(IconSize)
            )
        }
    }
}

/** NuvioTV fork: shows [player] above the window. Compose only draws the solid logo until its first frame. */
@Composable
private fun NeonLaunchAnimation(
    state: LaunchAnimationState,
    player: NeonLaunchPlayer,
    fadingOut: Boolean,
    modifier: Modifier
) {
    val context = LocalContext.current
    var surfaceShowing by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        LaunchAnimationGpu.markSurfaceStarted(context.applicationContext)
        player.setListener(
            NeonLaunchPlayer.Listener(
                onFirstFrame = { surfaceShowing = true },
                onLit = { state.playing = false },
                onBegin = { state.sound?.start() },
                onLeave = { state.sound?.end() },
                onGone = {
                    state.playing = false
                    state.neonLeaving = false
                },
                onFailed = { state.neonLeaving = false }
            )
        )
        onDispose {
            player.release()
            LaunchAnimationGpu.markSurfaceFinished(context.applicationContext)
            // Taken off the screen halfway: a released player reports nothing more, so end the launch here.
            if (state.neonLeaving) {
                state.playing = false
                state.neonLeaving = false
            }
        }
    }
    LaunchedEffect(fadingOut) {
        if (fadingOut) player.leave()
    }
    // The first surface frame can be ready about a second before the system splash goes away.
    LaunchedEffect(player) {
        snapshotFlow { surfaceShowing }.first { it }
        withTimeoutOrNull(NEON_WINDOW_LIMIT_MS) { state.windowEntered.await() }
        withFrameNanos { }
        player.begin()
    }
    // Keys are swallowed while the launch plays, so it must not outlive a surface that never appears.
    LaunchedEffect(player) {
        delay(NEON_FIRST_FRAME_LIMIT_MS)
        if (!surfaceShowing) {
            state.playing = false
            state.neonLeaving = false
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (surfaceShowing) Modifier else Modifier.background(colorResource(R.color.splash_background))),
        contentAlignment = Alignment.Center
    ) {
        if (!surfaceShowing) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = stringResource(R.string.cd_nuvio_logo),
                modifier = Modifier.size(IconSize)
            )
        }
        AndroidView(
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    setZOrderOnTop(true)
                    holder.setFormat(PixelFormat.TRANSLUCENT)
                    holder.addCallback(player)
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun SurfaceLaunchAnimation(state: LaunchAnimationState, fadingOut: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val background = colorResource(R.color.splash_background)
    val density = LocalDensity.current
    val spinnerSize = NuvioTheme.spacing.xxxl
    val spinnerBrush = NuvioTheme.palette.accentBrush()
    var surfaceShowing by remember { mutableStateOf(false) }
    var surfaceFailed by remember { mutableStateOf(false) }
    val player = remember(state) {
        val spinnerPx = with(density) { spinnerSize.toPx() }
        LaunchAnimationPlayer(
            context = context,
            resource = state.resource,
            background = background.toArgb(),
            sizePx = with(density) { WordmarkSize.roundToPx() },
            openingScale = OpeningSize / WordmarkSize,
            revealFraction = WORDMARK_REVEAL,
            spinner = LaunchAnimationPlayer.Spinner(spinnerPx, with(density) { SpinnerOffset.toPx() }),
            onFirstFrame = { surfaceShowing = true }
        )
    }
    DisposableEffect(player) {
        LaunchAnimationGpu.markSurfaceStarted(context.applicationContext)
        onDispose {
            player.release()
            LaunchAnimationGpu.markSurfaceFinished(context.applicationContext)
        }
    }
    LaunchedEffect(player, spinnerBrush) {
        player.setSpinnerBrush(spinnerBrush, with(density) { spinnerSize.toPx() })
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) {
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        val opening = launch {
            withFrameNanos { }
            delay(OPENING_HOLD_MS)
        }
        withTimeoutOrNull(500) { state.windowEntered.await() }
        val duration = player.prepared.await()
        opening.join()
        if (duration != null) {
            val finished = CompletableDeferred<Unit>()
            state.startLogoSound()
            player.play(duration) { finished.complete(Unit) }
            finished.await()
        } else {
            surfaceFailed = true
        }
        state.playing = false
    }
    LaunchedEffect(fadingOut) {
        if (fadingOut) player.fadeOut()
    }

    // Compose must stay transparent under a visible surface, or the overlay's own fade would
    // darken Home twice while the surface fades out.
    val composeSplash = !surfaceShowing || surfaceFailed
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (composeSplash) Modifier.background(background) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (composeSplash) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = stringResource(R.string.cd_nuvio_logo),
                modifier = Modifier.size(IconSize)
            )
        }
        if (!surfaceFailed) {
            AndroidView(
                factory = { viewContext ->
                    SurfaceView(viewContext).apply {
                        setZOrderOnTop(true)
                        holder.setFormat(PixelFormat.TRANSLUCENT)
                        holder.addCallback(player)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        AnimatedVisibility(
            visible = surfaceFailed && !state.playing,
            modifier = Modifier.offset(y = SpinnerOffset),
            enter = fadeIn(tween(delayMillis = 400))
        ) {
            LoadingIndicator(modifier = Modifier.size(spinnerSize))
        }
    }
}

@Composable
private fun WindowLaunchAnimation(state: LaunchAnimationState, modifier: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { WordmarkSize.roundToPx() }
    val loaded = remember(state) { CompletableDeferred<LottieComposition?>() }
    var composition by remember(state) { mutableStateOf<LottieComposition?>(null) }
    LaunchedEffect(state) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                LottieCompositionFactory.fromRawResSync(context.applicationContext, state.resource, null).value
                    // NuvioTV fork: Alpha marks are base64 image layers; decode them for this drawable too.
                    ?.also(::decodeLaunchAnimationImages)
            }.getOrNull()
        }
        composition = result
        loaded.complete(result)
    }
    val drawable = remember(composition, sizePx) {
        composition?.let { loadedComposition ->
            LottieDrawable().apply {
                setComposition(loadedComposition)
                setBounds(0, 0, sizePx, sizePx)
            }
        }
    }
    val progress = remember(state) { Animatable(0f) }
    val started by remember(state) { derivedStateOf { progress.value > 0f } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) {
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        val opening = launch {
            withFrameNanos { }
            delay(OPENING_HOLD_MS)
        }
        withTimeoutOrNull(500) { state.windowEntered.await() }
        val loadedComposition = loaded.await()
        opening.join()
        if (loadedComposition != null) {
            // This path follows the device's animation speed; the sound cannot, so it only plays at normal speed.
            if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 1f) state.startLogoSound()
            progress.animateTo(1f, tween(loadedComposition.duration.roundToInt(), easing = LinearEasing))
        }
        state.playing = false
    }

    Box(
        modifier = modifier.fillMaxSize().background(colorResource(R.color.splash_background)),
        contentAlignment = Alignment.Center
    ) {
        val lottie = drawable
        if (lottie == null || !started) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = stringResource(R.string.cd_nuvio_logo),
                modifier = Modifier.size(IconSize)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(WordmarkSize)
                    .graphicsLayer {
                        val reveal = (progress.value / WORDMARK_REVEAL).coerceIn(0f, 1f)
                        val scale = lerp(OpeningSize / WordmarkSize, 1f, EaseInOut.transform(reveal))
                        scaleX = scale
                        scaleY = scale
                    }
                    .drawBehind {
                        drawIntoCanvas { canvas ->
                            lottie.progress = progress.value
                            lottie.draw(canvas.nativeCanvas)
                        }
                    }
            )
        }
        AnimatedVisibility(
            visible = !state.playing,
            modifier = Modifier.offset(y = SpinnerOffset),
            enter = fadeIn(tween(delayMillis = 400))
        ) {
            LoadingIndicator(modifier = Modifier.size(NuvioTheme.spacing.xxxl))
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun LaunchAnimationPlayer.setSpinnerBrush(brush: Brush, sizePx: Float) = when (brush) {
    is ShaderBrush -> setSpinnerPaint(brush.createShader(Size(sizePx, sizePx)), 0)
    is SolidColor -> setSpinnerPaint(null, brush.value.toArgb())
    else -> setSpinnerPaint(null, Color.White.toArgb())
}
