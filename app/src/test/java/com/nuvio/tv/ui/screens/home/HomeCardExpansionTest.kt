package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.HomeRowDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCardExpansionTest {

    private fun expansion(
        decoration: HomeRowDecoration = HomeRowDecoration.NONE,
        landscape: Boolean = false,
        expand: Boolean = true,
        trailer: Boolean = true,
        rowStyleTrailers: Boolean = true,
        target: FocusedPosterTrailerPlaybackTarget = FocusedPosterTrailerPlaybackTarget.HERO_MEDIA
    ) = homeCardExpansion(decoration, landscape, expand, trailer, rowStyleTrailers, target)

    @Test
    fun `trailer settings never change whether a portrait poster widens`() {
        for (trailer in listOf(true, false)) {
            for (target in FocusedPosterTrailerPlaybackTarget.entries) {
                assertTrue(expansion(trailer = trailer, target = target).widens)
                assertFalse(expansion(expand = false, trailer = trailer, target = target).widens)
            }
        }
    }

    @Test
    fun `only plain portrait rows widen`() {
        assertFalse(expansion(landscape = true).widens)
        assertFalse(expansion(decoration = HomeRowDecoration.RANK).widens)
        assertFalse(expansion(decoration = HomeRowDecoration.TIMELINE).widens)
    }

    @Test
    fun `trailer goes to the hero when the card has no room for it`() {
        val inCard = FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD
        assertTrue(expansion(target = inCard).trailerInCard)
        assertTrue(expansion(target = inCard, landscape = true).trailerInCard)
        assertFalse(expansion(target = inCard, expand = false).trailerInCard)
        assertFalse(expansion(target = inCard, decoration = HomeRowDecoration.RANK).trailerInCard)
    }

    @Test
    fun `spotlight and expanding rows follow their own settings`() {
        for (decoration in listOf(HomeRowDecoration.EXPAND, HomeRowDecoration.SPOTLIGHT)) {
            assertEquals(
                HomeCardExpansion(widens = true, trailerInCard = false),
                expansion(decoration = decoration, expand = false, rowStyleTrailers = false)
            )
        }
    }
}
