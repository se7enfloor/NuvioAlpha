package com.nuvio.tv.core.artwork

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A face in pixels: where its middle is across the art, and the distance between its eyes. */
internal data class ArtFace(val x: Float, val eyes: Float)

/** Pixel rules behind [SpotlightArtResolver]; no Android types, so they are unit tested. */
internal object SpotlightCrop {
    /** Width / height of a spotlight card. */
    const val CARD_ASPECT = 0.8f

    // Measured on 341 textless posters of 99 popular titles (25 December): empty ones score
    // 0..0.18, the good poster of The Godfather on plain black 0.26.
    private const val MIN_BUSY = 0.20f
    private const val BUSY_DEVIATION = 8f
    private const val GRID_W = 60
    private const val GRID_H = 90
    private const val CELL = 6
    /** Share of a 2:3 poster a card shows, from the top. */
    private const val VISIBLE = 0.8f

    private const val FRAME_DEVIATION = 12f
    private const val FRAME_SPREAD = 12f
    /** Darker borders vanish into the art and the page; only lighter ones look like a frame. */
    private const val FRAME_MIN_LUMA = 90f
    private const val FRAME_CORNER = 4

    /** Reach of a face to each side of its middle, in eye distances. */
    private const val FACE_REACH = 1.2f
    /** Detail elsewhere must beat the centre by this much before the crop leaves it. */
    private const val DETAIL_LEAD = 1.15

    fun isUsablePoster(pixels: IntArray, w: Int, h: Int): Boolean =
        w >= GRID_W && h >= GRID_H && !isEmpty(pixels, w, h) && !isFramed(pixels, w, h)

    /** Little more than a plain ground: a sky, a lone logo. */
    fun isEmpty(pixels: IntArray, w: Int, h: Int): Boolean {
        val small = shrink(pixels, w, h, GRID_W, GRID_H)
        var busy = 0
        var cells = 0
        for (cy in 0..(GRID_H * VISIBLE).toInt() - CELL step CELL) {
            for (cx in 0..GRID_W - CELL step CELL) {
                var sum = 0f
                var squares = 0f
                for (y in cy until cy + CELL) for (x in cx until cx + CELL) {
                    val v = small[y * GRID_W + x]
                    sum += v
                    squares += v * v
                }
                if (deviation(sum, squares, CELL * CELL) >= BUSY_DEVIATION) busy++
                cells++
            }
        }
        return busy < cells * MIN_BUSY
    }

    /** The top and both sides are one even light strip. The bottom is cut off by the card. */
    fun isFramed(pixels: IntArray, w: Int, h: Int): Boolean = (0..1).any { depth ->
        val sideEnd = (h * VISIBLE).toInt() - FRAME_CORNER
        val edges = listOf(
            edge(FRAME_CORNER, w - FRAME_CORNER) { luma(pixels[depth * w + it]) },
            edge(FRAME_CORNER, sideEnd) { luma(pixels[it * w + depth]) },
            edge(FRAME_CORNER, sideEnd) { luma(pixels[it * w + w - 1 - depth]) }
        )
        val darkest = edges.minOf { it.first }
        edges.all { it.second <= FRAME_DEVIATION } &&
            edges.maxOf { it.first } - darkest <= FRAME_SPREAD &&
            darkest >= FRAME_MIN_LUMA
    }

    /**
     * Where a card cuts wide art, as a horizontal alignment bias (-1 left edge, 0 centre, 1 right
     * edge): on the faces, or else on the part with clearly more detail, or else in the middle.
     */
    fun biasFor(pixels: IntArray, w: Int, h: Int, faces: List<ArtFace>): Float {
        val crop = h * CARD_ASPECT
        val room = w - crop
        if (room <= 1f) return 0f
        val left = if (faces.isNotEmpty()) leftForFaces(faces, w, crop, room) else leftForDetail(pixels, w, h, crop, room)
        return (2f * left / room - 1f).coerceIn(-1f, 1f)
    }

    private fun leftForFaces(faces: List<ArtFace>, w: Int, crop: Float, room: Float): Float {
        var best = 0f
        var bestLeft = -1f
        var left = 0f
        while (left <= room) {
            val inside = faces.filter {
                it.x - FACE_REACH * it.eyes >= left && it.x + FACE_REACH * it.eyes <= left + crop
            }
            if (inside.isNotEmpty()) {
                val middle = (inside.minOf { it.x - it.eyes } + inside.maxOf { it.x + it.eyes }) / 2f
                val offCentre = abs(middle - (left + crop / 2f)) / w
                val score = inside.sumOf { it.eyes.toDouble() }.toFloat() * (1f - offCentre * 0.5f)
                if (score > best) {
                    best = score
                    bestLeft = left
                }
            }
            left += 4f
        }
        // No face fits whole: centre on the largest.
        return if (bestLeft >= 0f) bestLeft else (faces.maxBy { it.eyes }.x - crop / 2f).coerceIn(0f, room)
    }

    private fun leftForDetail(pixels: IntArray, w: Int, h: Int, crop: Float, room: Float): Float {
        val gw = 96
        val gh = 54
        val small = shrink(pixels, w, h, gw, gh)
        val columns = DoubleArray(gw)
        // The bottom quarter lies under the logo.
        for (y in 0 until gh * 3 / 4) for (x in 1 until gw) {
            columns[x] += abs(small[y * gw + x] - small[y * gw + x - 1]).toDouble()
            if (y > 0) columns[x] += abs(small[y * gw + x] - small[(y - 1) * gw + x]).toDouble()
        }
        val span = (gw * crop / w).toInt().coerceIn(1, gw)
        val centre = (gw - span) / 2
        fun detailFrom(start: Int): Double = (start until start + span).sumOf { columns[it] }
        val best = (0..gw - span).maxBy(::detailFrom)
        return if (detailFrom(best) > detailFrom(centre) * DETAIL_LEAD) {
            (best * w.toFloat() / gw).coerceIn(0f, room)
        } else {
            room / 2f
        }
    }

    /** Mean and deviation of the brightness along one edge. */
    private inline fun edge(from: Int, until: Int, value: (Int) -> Float): Pair<Float, Float> {
        var sum = 0f
        var squares = 0f
        for (i in from until until) {
            val v = value(i)
            sum += v
            squares += v * v
        }
        val count = (until - from).coerceAtLeast(1)
        return sum / count to deviation(sum, squares, count)
    }

    private fun deviation(sum: Float, squares: Float, count: Int): Float {
        val mean = sum / count
        return sqrt(max(0f, squares / count - mean * mean))
    }

    private fun luma(argb: Int): Float =
        0.2126f * ((argb shr 16) and 0xff) + 0.7152f * ((argb shr 8) and 0xff) + 0.0722f * (argb and 0xff)

    /** Brightness, averaged down to [tw] x [th]. */
    private fun shrink(pixels: IntArray, w: Int, h: Int, tw: Int, th: Int): FloatArray {
        val out = FloatArray(tw * th)
        for (ty in 0 until th) {
            val y0 = ty * h / th
            val y1 = min(h, max(y0 + 1, (ty + 1) * h / th))
            for (tx in 0 until tw) {
                val x0 = tx * w / tw
                val x1 = min(w, max(x0 + 1, (tx + 1) * w / tw))
                var sum = 0f
                for (y in y0 until y1) for (x in x0 until x1) sum += luma(pixels[y * w + x])
                out[ty * tw + tx] = sum / ((y1 - y0) * (x1 - x0))
            }
        }
        return out
    }
}
