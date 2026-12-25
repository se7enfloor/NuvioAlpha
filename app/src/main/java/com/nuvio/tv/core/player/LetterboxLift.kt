package com.nuvio.tv.core.player

import android.util.LruCache

/** The most a wide hero trailer with baked-in bars is enlarged in total. */
const val HERO_LETTERBOX_MAX_ZOOM = 1.15f

/**
 * How a trailer with baked-in black bars is moved so that its picture starts at the top edge.
 * [shift] is a fraction of the view height, upwards when negative.
 */
data class LetterboxLift(val scale: Float, val shift: Float) {
    companion object {
        val None = LetterboxLift(1f, 0f)
    }
}

/**
 * [letterboxZoom] is the enlargement that would hide the bars completely, [outerZoom] what the
 * parent already applies around the same centre, [maxZoom] the limit for both together. What the
 * enlargement leaves of the top bar is moved out of the view.
 */
fun letterboxLift(letterboxZoom: Float, outerZoom: Float, maxZoom: Float): LetterboxLift {
    if (letterboxZoom <= 1f || outerZoom <= 0f) return LetterboxLift.None
    val total = letterboxZoom.coerceAtMost(maxZoom).coerceAtLeast(outerZoom)
    val barLeft = ((1f - total / letterboxZoom) / 2f).coerceAtLeast(0f)
    return LetterboxLift(scale = total / outerZoom, shift = -barLeft / outerZoom)
}

/** Bars found earlier in this session, so a trailer opened again starts in its final place. */
object LetterboxMemory {
    private val zooms = LruCache<String, Float>(64)

    fun get(videoUrl: String?): Float? = videoUrl?.let(zooms::get)

    fun put(videoUrl: String?, zoom: Float) {
        if (videoUrl != null) zooms.put(videoUrl, zoom)
    }
}
