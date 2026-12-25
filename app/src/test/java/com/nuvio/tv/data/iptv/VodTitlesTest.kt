package com.nuvio.tv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VodTitlesTest {
    private fun assertSameTitle(tmdb: String, provider: String) =
        assertEquals(provider, VodTitles.coreKey(tmdb), VodTitles.coreKey(provider))

    @Test
    fun `turkish titles match with the provider's tags around them`() {
        assertSameTitle("Kış Uykusu", "TR - Kış Uykusu (2014)")
        assertSameTitle("Bir Zamanlar Anadolu'da", "TR | Bir Zamanlar Anadolu'da (2011) 1080p")
        assertSameTitle("Müslüm", "[TR] Müslüm - 2018")
        assertSameTitle("Ölümlü Dünya", "|TR| Ölümlü Dünya 4K")
        assertSameTitle("Düğün Dernek", "Düğün Dernek 2013")
    }

    @Test
    fun `different turkish titles stay apart`() {
        assertNotEquals(VodTitles.coreKey("Düğün Dernek"), VodTitles.coreKey("Düğün Dernek 2: Sünnet"))
        assertNotEquals(VodTitles.coreKey("Recep İvedik 5"), VodTitles.coreKey("Recep İvedik 6"))
    }

    @Test
    fun `a title that is only a year is kept`() {
        assertEquals("1917", VodTitles.coreKey("1917"))
    }

    @Test
    fun `years a year apart or unknown match`() {
        assertTrue(VodTitles.yearsMatch(2014, 2015))
        assertTrue(VodTitles.yearsMatch(null, 2015))
        assertTrue(VodTitles.yearsMatch(2014, null))
        assertFalse(VodTitles.yearsMatch(2013, 2015))
    }
}
