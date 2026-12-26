package com.nuvio.tv.data.iptv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VodRefreshTest {
    private val hour = 60 * 60 * 1000L

    @Test
    fun `a list is due after the hours picked for the channel lists`() {
        val now = 100 * hour
        assertFalse(vodListDue(now - 11 * hour, now, vodRefreshMs(12)))
        assertTrue(vodListDue(now - 12 * hour, now, vodRefreshMs(12)))
        assertFalse(vodListDue(now - 12 * hour, now, vodRefreshMs(24)))
    }

    @Test
    fun `a list never stored is due`() = assertTrue(vodListDue(null, 0L, vodRefreshMs(24)))
}
