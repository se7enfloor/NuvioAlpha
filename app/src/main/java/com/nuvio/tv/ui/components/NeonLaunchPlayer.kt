package com.nuvio.tv.ui.components

import android.content.Context
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import com.nuvio.tv.BuildConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import org.json.JSONObject

/**
 * NuvioTV fork: the neon launch. It starts as the system splash (the solid logo in the centre); the logo turns into
 * a neon tube and slides left, its gold alpha slides right, and the name lights up between them. Once the app is
 * ready the sign goes out while the surface fades away.
 *
 * Runs on its own thread and OpenGL ES 2 surface because the main thread is busy for seconds at app start.
 * The pictures in assets/neon come from the sign's render; layout.json holds their places in render pixels.
 *
 * @param unit pixels per unit of the 1280 x 720 stage the animation was designed on
 */
internal class NeonLaunchPlayer(
    context: Context,
    private val logo: String,
    private val background: Int,
    private val unit: Float
) : SurfaceHolder.Callback {

    /**
     * All run on the main thread, except [onBegin] and [onLeave]: they are for the sound and run on the render
     * thread, with the frame they belong to. [onLit]: the sign has been on long enough to leave.
     */
    class Listener(
        val onFirstFrame: () -> Unit,
        val onLit: () -> Unit,
        val onBegin: () -> Unit,
        val onLeave: () -> Unit,
        val onGone: () -> Unit,
        val onFailed: () -> Unit
    )

    private class Picture(val texture: Int, val x: Float, val y: Float, val width: Float, val height: Float)

    /** Where a picture's own pixels land: offset from the surface centre and scale, in stage units. */
    private class Spot(val x: Float, val y: Float, val scale: Float)

    private val assets: AssetManager = context.applicationContext.assets
    private val thread = HandlerThread("NeonLaunch", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameCallback = Choreographer.FrameCallback(::onFrame)

    // Everything below is only touched on the render thread.
    private var listener: Listener? = null
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var idleSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var pendingSurface: Surface? = null
    private var width = 0
    private var height = 0

    private lateinit var pictures: Program
    private lateinit var solidLogo: Picture
    private lateinit var solidAlpha: Picture
    private lateinit var unlitSymbol: Picture
    private lateinit var unlitText: Picture
    private lateinit var unlitAlpha: Picture
    private lateinit var lit: List<Picture>

    private var ready = false
    private var released = false
    private var ended = false
    private var failed = false
    private var frameScheduled = false
    private var beginRequested = false
    private var leaveRequested = false
    private var firstFrameShown = false
    private var litReported = false
    private var startNanos = -1L
    private var leaveMs = Float.MAX_VALUE
    private var opacity = 1f
    private val pacing = Pacing()

    init {
        handler.post {
            val began = SystemClock.uptimeMillis()
            try {
                prepare()
                ready = true
                log("prepared in ${SystemClock.uptimeMillis() - began} ms")
                scheduleFrame()
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun setListener(listener: Listener) {
        handler.post {
            this.listener = listener
            if (failed) notify(listener.onFailed) else if (ended) notify(listener.onGone)
        }
    }

    /** Starts the clock. Until then the solid logo is held, because the system splash may still cover it. */
    fun begin() {
        handler.post {
            if (beginRequested) return@post
            beginRequested = true
            log("begin ${sinceProcessStart()} ms after process start")
            scheduleFrame()
        }
    }

    /** Puts the sign out and fades the surface away, once the sign has been lit. */
    fun leave() {
        handler.post { leaveRequested = true }
    }

    fun release() {
        handler.post {
            if (released) return@post
            released = true
            freeAll()
            thread.quitSafely()
        }
    }

    // region Surface

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        val surface = holder.surface
        handler.post {
            if (released || ended) return@post
            this.width = width
            this.height = height
            if (windowSurface == EGL14.EGL_NO_SURFACE) pendingSurface = surface
            scheduleFrame()
        }
    }

    /** The surface is unusable once this returns, so wait until the render thread has let go of it. */
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        val done = CountDownLatch(1)
        val posted = handler.post {
            pendingSurface = null
            destroyWindowSurface()
            done.countDown()
        }
        if (posted) done.await(1, TimeUnit.SECONDS)
    }

    private fun createWindowSurface(surface: Surface) {
        pendingSurface = null
        windowSurface = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(windowSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface ${EGL14.eglGetError()}" }
        check(EGL14.eglMakeCurrent(display, windowSurface, windowSurface, eglContext)) { "eglMakeCurrent" }
    }

    private fun destroyWindowSurface() {
        if (windowSurface == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(display, idleSurface, idleSurface, eglContext)
        EGL14.eglDestroySurface(display, windowSurface)
        windowSurface = EGL14.EGL_NO_SURFACE
    }

    // endregion

    // region Frame loop

    private fun scheduleFrame() {
        if (!ready || ended || released || frameScheduled) return
        if (windowSurface == EGL14.EGL_NO_SURFACE && pendingSurface == null) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun onFrame(frameTimeNanos: Long) {
        frameScheduled = false
        if (released || ended) return
        try {
            pendingSurface?.let(::createWindowSurface)
            if (windowSurface == EGL14.EGL_NO_SURFACE) return
            if (!beginRequested) {
                show(0f)
                return // begin() resumes the loop.
            }
            if (startNanos < 0) {
                startNanos = frameTimeNanos
                listener?.onBegin?.invoke()
            }
            val t = (frameTimeNanos - startNanos) / 1_000_000f
            if (t >= LIT_MS && !litReported) {
                litReported = true
                listener?.let { notify(it.onLit) }
            }
            if (leaveRequested && leaveMs == Float.MAX_VALUE && t >= LIT_MS) {
                leaveMs = t
                listener?.onLeave?.invoke()
            }
            if (t >= leaveMs + LEAVE_MS) {
                clear(0f)
                swap()
                ended = true
                log("gone ${sinceProcessStart()} ms after process start; $pacing")
                listener?.let { notify(it.onGone) }
                return
            }
            show(t)
            pacing.frame(frameTimeNanos)
            scheduleFrame()
        } catch (e: Exception) {
            fail(e)
        }
    }

    private fun show(t: Float) {
        draw(t)
        swap()
        if (firstFrameShown) return
        firstFrameShown = true
        log("first frame ${sinceProcessStart()} ms after process start")
        listener?.let { notify(it.onFirstFrame) }
    }

    private fun swap() {
        check(EGL14.eglSwapBuffers(display, windowSurface)) { "eglSwapBuffers ${EGL14.eglGetError()}" }
    }

    private fun fail(error: Exception) {
        Log.w(TAG, "Neon launch failed", error)
        if (released) return
        ended = true
        failed = true
        listener?.let { notify(it.onFailed) }
    }

    private fun notify(callback: () -> Unit) {
        mainHandler.post(callback)
    }

    // endregion

    // region Drawing

    private fun clear(opacity: Float) {
        GLES20.glClearColor(
            Color.red(background) / 255f * opacity,
            Color.green(background) / 255f * opacity,
            Color.blue(background) / 255f * opacity,
            opacity
        )
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    private fun draw(t: Float) {
        GLES20.glViewport(0, 0, width, height)
        opacity = 1f - smooth(ramp(t, leaveMs + 120f, leaveMs + LEAVE_MS))
        clear(opacity)
        val slide = smooth(ramp(t, SLIDE_FROM_MS, SLIDE_TO_MS))
        val signScale = SIGN_SCALE * (1f + 0.025f * smooth(ramp(t, 0f, LIT_MS)))
        val sign = Spot(-SIGN_X * signScale, -SIGN_Y * signScale, signScale)
        val symbol = Spot(
            mix(LOGO_X - SYMBOL_X * SYMBOL_START_SCALE, sign.x, slide),
            mix(-SYMBOL_Y * SYMBOL_START_SCALE, sign.y, slide),
            mix(SYMBOL_START_SCALE, signScale, slide)
        )
        val levels = FloatArray(PARTS) { level(it, t) }
        val glass = 1f - ramp(t, leaveMs + 60f, leaveMs + 260f)

        GLES20.glEnable(GLES20.GL_BLEND)
        pictures.use(width, height)
        blendOver()
        drawPicture(unlitSymbol, symbol, dimmed(levels[SYMBOL]), glass * ramp(t, 40f, 200f))
        drawPicture(unlitText, sign, dimmed(levels[NAME]), glass * ramp(t, 600f, SLIDE_TO_MS))
        val alphaOn = ramp(t, ON_MS[ALPHA], ON_MS[ALPHA] + 260f)
        drawPicture(unlitAlpha, sign, dimmed(levels[ALPHA]), glass * alphaOn)
        blendLight()
        lit.forEachIndexed { part, picture ->
            drawPicture(picture, if (part == SYMBOL) symbol else sign, levels[part], levels[part])
        }

        blendOver()
        drawPicture(solidLogo, Spot(-LOGO_PIXELS / 2f * LOGO_SCALE, -LOGO_PIXELS / 2f * LOGO_SCALE, LOGO_SCALE), 1f, 1f - ramp(t, 60f, 260f))
        // The gold alpha slides from its place on the logo to its place on the sign and turns into neon there.
        val alphaScale = LOGO_SCALE * mix(1f, signScale / ALPHA_START_SCALE, slide)
        val alphaX = mix((GOLD_X - LOGO_PIXELS / 2f) * LOGO_SCALE, sign.x + ALPHA_X * signScale, slide)
        val alphaY = mix((GOLD_Y - LOGO_PIXELS / 2f) * LOGO_SCALE, sign.y + ALPHA_Y * signScale, slide)
        drawPicture(solidAlpha, Spot(alphaX - GOLD_X * alphaScale, alphaY - GOLD_Y * alphaScale, alphaScale), 1f, 1f - alphaOn)
    }

    private fun dimmed(level: Float) = 1f - 0.65f * level

    /** Brightness of one part of the sign: it crackles on, flickers now and then while waiting, and crackles off. */
    private fun level(part: Int, t: Float): Float {
        val since = t - ON_MS[part]
        if (since < 0f || t == 0f) return 0f
        var level = 0.95f + 0.035f * sin(t * 0.31f + part * 2f) + 0.03f * (noise(floor(t / 33f), part) - 0.5f)
        if (since < IGNITE_MS) {
            level *= if (noise(floor(t / 45f), part + 9) < since / IGNITE_MS * 0.9f + 0.15f) 1f else 0.08f
        } else if (t > LIT_MS && t < leaveMs) {
            val shifted = t + part * 1370f
            if (noise(floor(shifted / 1700f), part + 20) < FLICKER_CHANCE[part] && shifted % 1700f < 300f) {
                level *= if (noise(floor(t / 44f), part + 30) > 0.52f) 1f else 0.2f
            }
        }
        if (t > leaveMs) {
            val sinceOff = t - leaveMs - part * 20f
            level *= if (sinceOff > 200f) 0f else if (noise(floor(t / 40f), part + 50) > 0.45f) 0.8f else 0.12f
        }
        return level.coerceIn(0f, 1f)
    }

    /** Light adds up without burning out ("screen"); the surface keeps its own transparency. */
    private fun blendLight() =
        GLES20.glBlendFuncSeparate(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_COLOR, GLES20.GL_ZERO, GLES20.GL_ONE)

    private fun blendOver() =
        GLES20.glBlendFuncSeparate(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ZERO, GLES20.GL_ONE)

    private fun drawPicture(picture: Picture, spot: Spot, brightness: Float, alpha: Float) {
        if (alpha <= 0f) return
        val scale = spot.scale * unit
        GLES20.glUniform4f(
            pictures.rect,
            width / 2f + spot.x * unit + picture.x * scale,
            height / 2f + spot.y * unit + picture.y * scale,
            picture.width * scale,
            picture.height * scale
        )
        val light = brightness * (if (picture in lit) 1f else alpha) * opacity
        GLES20.glUniform4f(pictures.level, light, light, light, alpha)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture.texture)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    // endregion

    // region Preparation

    private fun prepare() {
        createContext()
        val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        corners.put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).position(0)
        // Kept on the GPU: with a client-side pointer the buffer is collected and the corners turn to garbage.
        val buffer = IntArray(1).also { GLES20.glGenBuffers(1, it, 0) }[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 32, corners, GLES20.GL_STATIC_DRAW)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, 0)
        pictures = Program(PICTURE_FRAGMENT)

        val layout = JSONObject(assets.open("$FOLDER/layout.json").bufferedReader().use { it.readText() })
        fun picture(name: String): Picture {
            val place = layout.getJSONArray(name)
            fun at(i: Int) = place.getDouble(i).toFloat()
            return Picture(loadTexture("$FOLDER/$name.webp"), at(0), at(1), at(2), at(3))
        }
        solidLogo = picture("${logo}_logo")
        solidAlpha = picture("alpha_gold")
        unlitSymbol = picture("unlit_symbol")
        unlitText = picture("unlit_text")
        unlitAlpha = picture("unlit_alpha")
        lit = listOf("${logo}_symbol", "${logo}_name", "${logo}_word", "alpha").map(::picture)
        val error = GLES20.glGetError()
        check(error == GLES20.GL_NO_ERROR) { "GL error $error" }
    }

    private fun createContext() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "eglChooseConfig" }
        config = configs[0]
        eglContext = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        // Lets the textures load before the window has a surface.
        idleSurface = EGL14.eglCreatePbufferSurface(
            display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
        )
        check(EGL14.eglMakeCurrent(display, idleSurface, idleSurface, eglContext)) { "eglMakeCurrent" }
    }

    private fun loadTexture(path: String): Int {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = checkNotNull(assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }) { path }
        val id = newTexture()
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        return id
    }

    private fun newTexture(): Int {
        val id = IntArray(1).also { GLES20.glGenTextures(1, it, 0) }[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return id
    }

    private class Program(fragment: String) {
        private val id = GLES20.glCreateProgram()
        val rect: Int
        val level: Int
        private val size: Int

        init {
            for ((type, source) in listOf(GLES20.GL_VERTEX_SHADER to VERTEX, GLES20.GL_FRAGMENT_SHADER to fragment)) {
                val shader = GLES20.glCreateShader(type)
                GLES20.glShaderSource(shader, source)
                GLES20.glCompileShader(shader)
                val ok = IntArray(1).also { GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, it, 0) }[0]
                check(ok != 0) { GLES20.glGetShaderInfoLog(shader) }
                GLES20.glAttachShader(id, shader)
            }
            GLES20.glBindAttribLocation(id, 0, "aCorner")
            GLES20.glLinkProgram(id)
            val ok = IntArray(1).also { GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, it, 0) }[0]
            check(ok != 0) { GLES20.glGetProgramInfoLog(id) }
            rect = GLES20.glGetUniformLocation(id, "uRect")
            level = GLES20.glGetUniformLocation(id, "uLevel")
            size = GLES20.glGetUniformLocation(id, "uSize")
        }

        fun use(width: Int, height: Int) {
            GLES20.glUseProgram(id)
            GLES20.glUniform2f(size, width.toFloat(), height.toFloat())
        }
    }

    // endregion

    private fun freeAll() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (windowSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, windowSurface)
        if (idleSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, idleSurface)
        if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
        windowSurface = EGL14.EGL_NO_SURFACE
        // The display is shared with the rest of the app, so it is not terminated.
        EGL14.eglReleaseThread()
    }

    /** Frame pacing for the test build's log. */
    private class Pacing {
        private var last = -1L
        private var frames = 0
        private var over25 = 0
        private var over50 = 0
        private var longest = 0f

        fun frame(nanos: Long) {
            if (last >= 0) {
                val gap = (nanos - last) / 1_000_000f
                frames++
                if (gap > 25f) over25++
                if (gap > 50f) over50++
                longest = maxOf(longest, gap)
            }
            last = nanos
        }

        override fun toString() = "$frames frames, >25ms $over25, >50ms $over50, longest ${longest.roundToInt()} ms"
    }

    companion object {
        private const val TAG = "NeonLaunch"
        private const val FOLDER = "neon"

        private const val PARTS = 4
        private const val SYMBOL = 0
        private const val NAME = 1
        private const val WORD = 2
        private const val ALPHA = 3

        // Milliseconds after begin().
        private const val SLIDE_FROM_MS = 300f
        private const val SLIDE_TO_MS = 800f
        private const val LIT_MS = 1650f
        private const val IGNITE_MS = 320f
        private val ON_MS = floatArrayOf(0f, 760f, 960f, 1110f)
        private val FLICKER_CHANCE = floatArrayOf(0.05f, 0.05f, 0.4f, 0.7f)
        /** From the sign going out to the surface being gone. */
        private const val LEAVE_MS = 450f

        // The splash files hold the logo at 95% so that Android's circle does not cut the alpha; these pictures are full size.
        private const val LOGO_SHRINK = 0.95f

        // Centres of the sign, its symbol and its alpha in render pixels, and their scales on the stage.
        private const val SIGN_X = 859.5f
        private const val SIGN_Y = 343f
        private const val SIGN_SCALE = 0.337f
        private const val SYMBOL_X = 371.5f
        private const val SYMBOL_Y = 350f
        private const val SYMBOL_START_SCALE = 0.483f * LOGO_SHRINK
        private const val ALPHA_X = 1488.5f
        private const val ALPHA_Y = 168.5f
        private const val ALPHA_START_SCALE = 0.432f * LOGO_SHRINK

        // The system splash: a 770 px picture shown 288 dp wide. The logo sits a little right of its centre.
        private const val LOGO_PIXELS = 770f
        private const val LOGO_SCALE = 384f / LOGO_PIXELS * LOGO_SHRINK
        private const val LOGO_X = 5.5f * LOGO_SHRINK
        private const val GOLD_X = 502.9f
        private const val GOLD_Y = 219f

        fun log(message: String) {
            if (BuildConfig.IS_DEBUG_BUILD) Log.i(TAG, message)
        }

        fun sinceProcessStart(): Long = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()

        private fun ramp(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
        private fun smooth(q: Float) = q * q * (3f - 2f * q)
        private fun mix(a: Float, b: Float, q: Float) = a + (b - a) * q
        private fun noise(a: Float, b: Int): Float {
            val s = sin(a * 127.1 + b * 311.7) * 43758.5453
            return (s - floor(s)).toFloat()
        }

        private const val VERTEX = """
            attribute vec2 aCorner;
            uniform vec4 uRect;
            uniform vec2 uSize;
            varying vec2 vPoint;
            void main() {
                vec2 p = uRect.xy + aCorner * uRect.zw;
                gl_Position = vec4(p.x / uSize.x * 2.0 - 1.0, 1.0 - p.y / uSize.y * 2.0, 0.0, 1.0);
                vPoint = aCorner;
            }
        """
        private const val PICTURE_FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec4 uLevel;
            varying vec2 vPoint;
            void main() { gl_FragColor = texture2D(uTexture, vPoint) * uLevel; }
        """
    }
}
