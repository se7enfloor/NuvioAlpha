package com.nuvio.tv.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nuvio.tv.R

/**
 * NuvioTV fork: the quiet sound of the launch animation, or silence when it is turned off in settings.
 *
 * The files are made for the animations: launch_neon_on crackles exactly where [NeonLaunchPlayer] flickers and
 * launch_logo follows the marks of raw/splash, so changing either timing means making the sounds again.
 * Loading starts with the object, long before the animation does. It never takes audio focus. Safe on any thread.
 */
internal class LaunchSound(context: Context, private val neon: Boolean) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val on: Int
    private val off: Int
    private var onStream = 0
    private var started = false
    private var ended = false
    private var released = false

    init {
        val app = context.applicationContext
        on = pool.load(app, if (neon) R.raw.launch_neon_on else R.raw.launch_logo, 1)
        off = if (neon) pool.load(app, R.raw.launch_neon_off, 1) else 0
    }

    /** The animation starts now. A sound that has not loaded yet is skipped rather than played late. */
    @Synchronized
    fun start() {
        if (released || started) return
        started = true
        onStream = pool.play(on, VOLUME, VOLUME, 1, 0, 1f)
        if (onStream == 0) Log.w(TAG, "Launch sound was not ready")
    }

    /** The neon sign goes out now: its hum fades into the sound of the sign powering down. */
    @Synchronized
    fun end() {
        if (released || ended || !neon || !started) return
        ended = true
        pool.play(off, VOLUME, VOLUME, 1, 0, 1f)
        val handler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        for (step in 1..FADE_STEPS) {
            handler.postDelayed({ fadeOn(VOLUME * (1f - step / FADE_STEPS.toFloat())) }, step * FADE_STEP_MS)
        }
    }

    @Synchronized
    private fun fadeOn(volume: Float) {
        if (released || onStream == 0) return
        if (volume > 0f) pool.setVolume(onStream, volume, volume) else pool.stop(onStream)
    }

    /** Silences everything, for example when the app is left during the launch. */
    @Synchronized
    fun release() {
        if (released) return
        released = true
        pool.release()
    }

    private companion object {
        const val TAG = "LaunchSound"
        /** Of the files' own level, chosen by ear on the TV: about 4.5 dB down. */
        const val VOLUME = 0.6f
        const val FADE_STEPS = 10
        const val FADE_STEP_MS = 20L
    }
}
