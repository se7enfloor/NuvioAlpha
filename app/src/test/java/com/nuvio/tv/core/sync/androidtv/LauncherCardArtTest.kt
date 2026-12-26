package com.nuvio.tv.core.sync.androidtv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherCardArtTest {

    @Test
    fun `logo keeps its shape and stays inside its box`() {
        for (aspect in listOf(0.5f, 1f, 2.5f, 5f, 12f)) {
            val (width, height) = LauncherCardArt.logoSize(aspect)
            assertEquals(aspect, width / height, 0.01f)
            assertTrue(width <= 500.5f && height <= 190.5f)
        }
    }

    @Test
    fun `file name follows art and logo and is the only name served`() {
        val name = LauncherCardArt.fileName("a", "b")
        assertEquals(name, LauncherCardArt.fileName("a", "b"))
        assertNotEquals(name, LauncherCardArt.fileName("a", "c"))
        assertTrue(LauncherCardArt.isCardName(name))
        assertFalse(LauncherCardArt.isCardName("../datastore/$name"))
        assertFalse(LauncherCardArt.isCardName("card1.tmp"))
    }
}
