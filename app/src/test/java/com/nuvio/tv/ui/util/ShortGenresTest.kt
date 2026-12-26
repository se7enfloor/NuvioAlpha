package com.nuvio.tv.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortGenresTest {
    @Test
    fun `two pairs show two genres, not four`() {
        assertEquals(listOf("Sci-Fi", "Fantasy"), shortGenres(listOf("Sci-Fi & Fantasy", "Action & Adventure")))
        assertEquals(listOf("Bilim Kurgu", "Fantazi"), shortGenres(listOf("Bilim Kurgu & Fantazi", "Aksiyon & Macera")))
    }

    @Test
    fun `single genres stay as they are`() {
        assertEquals(listOf("Drama", "Crime"), shortGenres(listOf("Drama", "Crime", "Mystery")))
        assertEquals(listOf("Drama", "War"), shortGenres(listOf("Drama", "War & Politics")))
    }

    @Test
    fun `the same genre is not shown twice`() {
        assertEquals(listOf("Action", "Adventure"), shortGenres(listOf("Action", "Action & Adventure")))
        assertEquals(emptyList<String>(), shortGenres(listOf(" ", "")))
    }
}
