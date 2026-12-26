package com.nuvio.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AllowedSourcesSelectionTest {
    private val items = listOf("A", "B", "C")

    @Test
    fun `picked ones stay picked, every one of them is the same as all`() {
        assertEquals(setOf("A"), normalizedSelection(setOf("A"), items))
        assertEquals(setOf("A", "C"), normalizedSelection(setOf("A", "C"), items))
        assertEquals(emptySet<String>(), normalizedSelection(setOf("A", "B", "C"), items))
        assertEquals(emptySet<String>(), normalizedSelection(emptySet(), items))
    }

    @Test
    fun `one that is gone does not count`() {
        assertEquals(setOf("A"), normalizedSelection(setOf("A", "Removed"), items))
    }
}
