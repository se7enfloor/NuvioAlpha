package com.nuvio.tv.livetv.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateDueTest {
    private val hour = 60L * 60L * 1000L
    private val now = 1_000L * hour

    private fun due(listAge: Long, guideAge: Long) =
        liveUpdateDue(listOf(now - listAge * hour), listOf(now - guideAge * hour), now, listHours = 12, guideHours = 24)

    @Test
    fun `nothing is due within the chosen hours`() = assertFalse(due(listAge = 11, guideAge = 23))

    @Test
    fun `lists and guides each follow their own hours`() {
        assertTrue(due(listAge = 13, guideAge = 1))
        assertFalse(due(listAge = 1, guideAge = 13))
        assertTrue(due(listAge = 1, guideAge = 25))
    }

    @Test
    fun `a list never saved is due`() =
        assertTrue(liveUpdateDue(listOf(0L), emptyList(), now, listHours = 12, guideHours = 24))
}
