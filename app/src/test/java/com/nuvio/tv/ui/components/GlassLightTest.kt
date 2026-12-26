package com.nuvio.tv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassLightTest {

    @Test
    fun `light is off at the start, brightest while crossing and faint at rest`() {
        assertEquals(0f, GlassLight.brightness(0f), 0.001f)
        assertEquals(40f / 255f, GlassLight.brightness(1f), 0.001f)
        assertTrue(GlassLight.brightness(0.6f) > GlassLight.brightness(1f))
    }

    @Test
    fun `band's picture holds the whole band`() {
        // Past its ends nothing is lit, at the top (full slant) and at the bottom (none).
        val from = GlassLight.BAND_FROM
        val to = from + GlassLight.BAND_SPAN
        for (y in listOf(0f, 0.5f, 1f)) {
            val slant = 0.45f * (1f - y)
            assertEquals(0f, GlassLight.bandLight((from + slant) / GlassLight.SLANT_SPAN, y), 0.001f)
            assertEquals(0f, GlassLight.bandLight((to + slant) / GlassLight.SLANT_SPAN, y), 0.001f)
        }
        assertTrue(GlassLight.bandLight(0f, 0f) > GlassLight.bandLight(0f, 1f))
    }

    @Test
    fun `streak is clear of its own shade, which ends inside the picture`() {
        assertEquals(0f, GlassLight.bandShade(-0.17f), 0.001f)
        assertTrue(GlassLight.bandShade(-0.17f - 0.05f) > 0.4f)
        assertTrue(GlassLight.bandShade(-0.17f + 0.05f) > 0.4f)
        for (y in listOf(0f, 0.5f, 1f)) {
            val slant = 0.45f * (1f - y)
            assertEquals(0f, GlassLight.bandShade((GlassLight.BAND_FROM + slant) / GlassLight.SLANT_SPAN), 0.001f)
            assertEquals(0f, GlassLight.bandShade((GlassLight.BAND_FROM + GlassLight.BAND_SPAN + slant) / GlassLight.SLANT_SPAN), 0.001f)
        }
    }
}
