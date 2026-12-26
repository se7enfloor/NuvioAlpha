package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlePanelSelectionTest {
    private val turkish = TrackInfo(index = 0, name = "Turkish", language = "tr", isSelected = true)

    @Test
    fun `switched off subtitles mark none even when a track still says selected`() {
        assertEquals(SubtitleOffLanguageKey, selectedSubtitleLanguageKey(listOf(turkish), -1, null))
        assertNull(selectedSubtitleOptionId(listOf(turkish), -1, null))
    }

    @Test
    fun `the playing track marks its own language`() {
        assertEquals("tr", selectedSubtitleLanguageKey(listOf(turkish), 0, null))
        assertEquals("internal:0", selectedSubtitleOptionId(listOf(turkish), 0, null))
    }
}
