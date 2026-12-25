package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterboxLiftTest {

    /** Top edge of the picture inside the bars, as a fraction of the view, after both transforms. */
    private fun pictureTop(zoom: Float, outer: Float, lift: LetterboxLift): Float =
        0.5f + outer * (lift.shift - lift.scale / zoom / 2f)

    @Test
    fun `trailer without bars stays as it is`() {
        assertEquals(LetterboxLift.None, letterboxLift(1f, 1.05f, 1.15f))
    }

    @Test
    fun `scope picture starts at the top edge for every option`() {
        val zoom = 1.34f
        for (max in listOf(1.05f, 1.10f, 1.15f)) {
            val lift = letterboxLift(zoom, 1.05f, max)
            assertEquals(max, lift.scale * 1.05f, 0.0001f)
            assertEquals(0f, pictureTop(zoom, 1.05f, lift), 0.0001f)
        }
    }

    @Test
    fun `thin bars are zoomed away without moving`() {
        val lift = letterboxLift(1.12f, 1.05f, 1.15f)
        assertEquals(1.12f, lift.scale * 1.05f, 0.0001f)
        assertEquals(0f, lift.shift, 0.0001f)
    }

    @Test
    fun `never smaller than the usual zoom`() {
        assertEquals(LetterboxLift(1f, 0f), letterboxLift(1.03f, 1.05f, 1.15f).let { it.copy(shift = it.shift + 0f) })
    }
}
