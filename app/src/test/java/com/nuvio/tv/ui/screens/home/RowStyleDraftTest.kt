package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.layout.RowSelector
import com.nuvio.tv.core.layout.RowSelectors
import com.nuvio.tv.core.layout.RowSize
import com.nuvio.tv.core.layout.RowSizes
import com.nuvio.tv.domain.model.HomeRowDecoration
import com.nuvio.tv.domain.model.HomeRowStyle
import com.nuvio.tv.domain.model.RankFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowStyleDraftTest {
    @After
    fun reset() {
        RowSizes.update(emptyMap())
        RowSelectors.update(emptyMap())
    }

    @Test
    fun `a saved style opens as itself`() {
        (HomeRowStyle.entries + null).forEach { style ->
            assertEquals(style, RowStyleDraft.startingAt(RowStyleKind.of(style), style, "row").style)
        }
    }

    @Test
    fun `another style keeps the row's orientation and has its own size and selector`() {
        RowSizes.update(mapOf("row" to RowSize.LARGE, "row#style:TIMELINE_LANDSCAPE" to RowSize.MEDIUM))
        RowSelectors.update(mapOf(RowSelectors.key("row", HomeRowDecoration.TIMELINE) to RowSelector.PINNED))
        val draft = RowStyleDraft.startingAt(RowStyleKind.TIMELINE, HomeRowStyle.LANDSCAPE, "row")
        assertEquals(HomeRowStyle.TIMELINE_LANDSCAPE, draft.style)
        assertEquals(RowSize.MEDIUM, draft.size)
        assertEquals(RowSelector.PINNED, draft.selector)
    }

    @Test
    fun `only spotlight and expanding posters start pinned`() {
        RowStyleKind.entries.filter { it != RowStyleKind.DEFAULT }.forEach { kind ->
            val pinned = kind == RowStyleKind.SPOTLIGHT_POSTER || kind == RowStyleKind.EXPANDING_POSTER
            assertEquals(
                if (pinned) RowSelector.PINNED else RowSelector.MOVING,
                RowStyleDraft.startingAt(kind, null, "row").selector
            )
        }
    }

    @Test
    fun `settings step to the end of their range and stop`() {
        val ranking = RowStyleDraft.startingAt(RowStyleKind.RANKING, null, "row")
        assertEquals(ranking, ranking.stepped(RowStyleSetting.RANK_FORMAT, -1))
        val wide = ranking.stepped(RowStyleSetting.RANK_FORMAT, 1).stepped(RowStyleSetting.ORIENTATION, 1)
        assertEquals(HomeRowStyle.TOP10_LANDSCAPE_WIDE, wide.style)
        assertEquals(RankFormat.CORNER, wide.stepped(RowStyleSetting.RANK_FORMAT, 1).stepped(RowStyleSetting.RANK_FORMAT, 1).rankFormat)
        val large = wide.stepped(RowStyleSetting.SIZE, 1)
        assertEquals(large, large.stepped(RowStyleSetting.SIZE, 1))
    }

    @Test
    fun `leaving a sized style for one without sizes goes back to the usual size`() {
        assertEquals(RowSize.MEDIUM, RowStyleDraft(RowStyleKind.DEFAULT).rowSize(RowStyleKind.POSTER))
        assertEquals(RowSize.MEDIUM, RowStyleDraft(RowStyleKind.TITLED_STRIP).rowSize(RowStyleKind.POSTER))
        assertNull(RowStyleDraft(RowStyleKind.TITLED_STRIP).rowSize(RowStyleKind.TITLED_STRIP))
        assertNull(RowStyleDraft(RowStyleKind.SPOTLIGHT_POSTER).rowSize(RowStyleKind.POSTER))
    }
}
