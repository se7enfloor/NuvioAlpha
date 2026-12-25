package com.nuvio.tv.core.artwork

import com.nuvio.tv.data.remote.api.TmdbImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotlightCropTest {
    private val w = 154
    private val h = 231

    private fun grey(v: Int) = (0xff shl 24) or (v shl 16) or (v shl 8) or v

    private fun art(width: Int, height: Int, value: (Int, Int) -> Int) =
        IntArray(width * height) { grey(value(it % width, it / width)) }

    private fun checks(x: Int, y: Int) = if ((x / 7 + y / 7) % 2 == 0) 30 else 200

    @Test
    fun `detailed poster is usable, plain one is not`() {
        assertTrue(SpotlightCrop.isUsablePoster(art(w, h, ::checks), w, h))
        assertTrue(SpotlightCrop.isEmpty(art(w, h) { _, _ -> 40 }, w, h))
    }

    @Test
    fun `detail only under the logo does not count`() {
        assertTrue(SpotlightCrop.isEmpty(art(w, h) { x, y -> if (y > h * 0.82f) checks(x, y) else 40 }, w, h))
    }

    @Test
    fun `light border is a frame, dark border is not`() {
        fun bordered(v: Int) = art(w, h) { x, y -> if (x < 6 || x >= w - 6 || y < 6) v else checks(x, y) }
        assertTrue(SpotlightCrop.isFramed(bordered(245), w, h))
        assertFalse(SpotlightCrop.isFramed(bordered(5), w, h))
    }

    @Test
    fun `crop follows a face to either side and stays inside the art`() {
        val plain = art(780, 439) { _, _ -> 90 }
        assertEquals(-1f, SpotlightCrop.biasFor(plain, 780, 439, listOf(ArtFace(60f, 50f))), 0.01f)
        assertEquals(1f, SpotlightCrop.biasFor(plain, 780, 439, listOf(ArtFace(770f, 50f))), 0.01f)
        assertEquals(0f, SpotlightCrop.biasFor(plain, 780, 439, listOf(ArtFace(390f, 50f))), 0.03f)
    }

    @Test
    fun `without faces the crop goes to clear detail, else stays centred`() {
        val right = art(780, 439) { x, y -> if (x > 520) checks(x, y) else 90 }
        assertTrue(SpotlightCrop.biasFor(right, 780, 439, emptyList()) > 0.4f)
        assertEquals(0f, SpotlightCrop.biasFor(art(780, 439) { _, _ -> 90 }, 780, 439, emptyList()), 0f)
        assertEquals(0f, SpotlightCrop.biasFor(art(200, 300, ::checks), 200, 300, listOf(ArtFace(20f, 10f))), 0f)
    }

    @Test
    fun `textless posters are ordered by rating and small ones skipped`() {
        val posters = listOf(
            TmdbImage(filePath = "/en", iso6391 = "en", voteAverage = 9.0, width = 2000),
            TmdbImage(filePath = "/low", voteAverage = 3.0, width = 2000),
            TmdbImage(filePath = "/small", voteAverage = 8.0, width = 300),
            TmdbImage(filePath = "/high", voteAverage = 6.0, width = 2000)
        )
        assertEquals(listOf("/high", "/low"), SpotlightArtResolver.textlessPosterPaths(posters))
    }
}
