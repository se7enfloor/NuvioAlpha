package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.artwork.ArtworkChoice
import com.nuvio.tv.core.artwork.withArtworkChoice
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CardArtworkChoiceTest {
    private fun meta(background: String?) = MetaPreview(
        id = "tt1", type = ContentType.MOVIE, name = "Film", poster = "poster", posterShape = PosterShape.POSTER,
        background = background, logo = "logo", description = null, releaseInfo = null, imdbRating = null,
        genres = emptyList(), landscapePoster = "wide"
    )

    @Test
    fun `a picked logo stands on the backdrop, not on the wide poster`() {
        val card = meta("backdrop").withArtworkChoice(ArtworkChoice(logo = "mine"))
        assertEquals("mine", card.logo)
        assertEquals("backdrop", card.background)
        assertNull(card.landscapePoster)
        assertEquals("poster", card.poster)
    }

    @Test
    fun `a picked backdrop is shown, the logo stays`() {
        val card = meta(null).withArtworkChoice(ArtworkChoice(backdrop = "mine"))
        assertEquals("mine", card.background)
        assertEquals("logo", card.logo)
        assertNull(card.landscapePoster)
    }

    @Test
    fun `the wide poster stays without a backdrop or a choice`() {
        assertEquals("wide", meta(null).withArtworkChoice(ArtworkChoice(logo = "mine")).landscapePoster)
        val untouched = meta("backdrop")
        assertSame(untouched, untouched.withArtworkChoice(null))
    }
}
