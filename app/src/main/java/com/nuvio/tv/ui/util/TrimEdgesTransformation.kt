package com.nuvio.tv.ui.util

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

/** Cuts the empty (transparent) edges off a logo, so its size on screen is the drawing's own. */
class TrimEdgesTransformation : Transformation() {
    override val cacheKey: String = "trim_edges"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (!input.hasAlpha() || width < 2 || height < 2) return input
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if ((pixels[y * width + x] ushr 24) <= EMPTY_ALPHA) continue
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                bottom = y
            }
        }
        if (right < left || bottom < top) return input
        if (left == 0 && top == 0 && right == width - 1 && bottom == height - 1) return input
        return Bitmap.createBitmap(input, left, top, right - left + 1, bottom - top + 1)
    }

    private companion object {
        const val EMPTY_ALPHA = 16
    }
}
