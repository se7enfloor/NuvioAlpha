package com.nuvio.tv.ui.components

import android.content.Context
import androidx.annotation.DrawableRes
import com.nuvio.tv.R

/**
 * NuvioTV fork: which launch animation plays. Kept on this device in plain preferences, because the launch needs
 * the answer in onCreate, before the profile's settings are read.
 */
internal object LaunchAnimationStyle {
    private const val PREFERENCES = "launch_animation"
    private const val KEY_NEON = "neon"
    private const val KEY_SOUND = "sound"

    fun isNeon(context: Context): Boolean = preferences(context).getBoolean(KEY_NEON, false)

    fun setNeon(context: Context, neon: Boolean) {
        preferences(context).edit().putBoolean(KEY_NEON, neon).apply()
    }

    fun isSoundOn(context: Context): Boolean = preferences(context).getBoolean(KEY_SOUND, true)

    fun setSoundOn(context: Context, on: Boolean) {
        preferences(context).edit().putBoolean(KEY_SOUND, on).apply()
    }

    /** The sound of the launch animation about to play, or null when it is turned off or cannot be made. */
    fun createSound(context: Context, neon: Boolean): LaunchSound? =
        if (isSoundOn(context)) runCatching { LaunchSound(context, neon) }.getOrNull() else null

    /** The player for the logo in use, or null when the usual launch animation should play. */
    fun createNeonPlayer(context: Context, @DrawableRes icon: Int): NeonLaunchPlayer? {
        if (!isNeon(context) || !LaunchAnimationGpu.surfaceSupported(context.applicationContext)) return null
        val logo = when (icon) {
            R.drawable.ic_splash_logo_arctic_blue -> "arctic_blue"
            R.drawable.ic_splash_logo_emerald -> "emerald"
            R.drawable.ic_splash_logo_rose_gold -> "rose_gold"
            R.drawable.ic_splash_logo_copper -> "copper"
            R.drawable.ic_splash_logo_graphite -> "graphite"
            else -> "original"
        }
        return NeonLaunchPlayer(
            context = context,
            logo = logo,
            background = context.getColor(R.color.splash_background),
            // The stage is 1280 units wide where the screen is 960 dp.
            unit = context.resources.displayMetrics.density * 0.75f
        )
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
