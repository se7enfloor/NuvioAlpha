package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.theme.UiEffects
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class RowLandingTest {
    private fun cards(count: Int, width: Int, gap: Int = 12) =
        List(count) { LandingCard(it, it * (width + gap), width) }

    private fun RowLanding.row(key: String, cards: List<LandingCard>) {
        rows[key] = { edge -> nearestLandingCard(edge, cards, END) }
    }

    @Before fun on() = UiEffects.updateHome(wideHero = true, heroGrow = true, quickRows = false, alignedRows = true)
    @After fun off() = UiEffects.updateHome(wideHero = true, heroGrow = true, quickRows = false, alignedRows = false)

    @Test
    fun `lands on the card at the same place, not the same number`() {
        val landing = RowLanding().apply { row("wide", cards(10, 268)) }
        landing.leaveFrom("posters", index = 4, start = 4 * 138)
        assertEquals(2, landing.landOn("wide"))
    }

    @Test
    fun `a card cut at the screen's end is not landed on`() {
        val landing = RowLanding().apply { row("wide", cards(10, 268)) }
        landing.leaveFrom("posters", index = 6, start = 6 * 138)
        assertEquals(2, landing.landOn("wide"))
    }

    @Test
    fun `a short row gives its last card, and the next row goes by that card`() {
        val landing = RowLanding().apply { row("short", cards(2, 126)); row("posters", cards(20, 126)) }
        landing.leaveFrom("first", index = 5, start = 5 * 138)
        assertEquals(1, landing.landOn("short"))
        landing.leaveFrom("short", index = 1, start = 138)
        assertEquals(1, landing.landOn("posters"))
    }

    @Test
    fun `going down and back up through wider cards returns to the same card`() {
        val landing = RowLanding().apply { row("posters", cards(20, 126)); row("wide", cards(10, 268)) }
        landing.leaveFrom("posters", index = 3, start = 3 * 138)
        val wide = landing.landOn("wide")!!
        landing.leaveFrom("wide", wide, wide * 280)
        assertEquals(3, landing.landOn("posters"))
    }

    @Test
    fun `off, or in a row without a rule, the usual entry stays`() {
        val landing = RowLanding().apply { row("posters", cards(20, 126)) }
        landing.leaveFrom("first", index = 3, start = 3 * 138)
        assertNull(landing.landOn("pinned"))
        off()
        assertNull(landing.landOn("posters"))
    }

    private companion object { const val END = 908 }
}
