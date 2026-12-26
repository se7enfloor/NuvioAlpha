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

    @Test
    fun `turkish titles match without their turkish letters`() {
        assertSameTitle("Organize İşler: Karun Hazinesi", "Organize İşler - Karun Hazinesi [4K] (2026)")
        assertSameTitle("Organize İşler: Karun Hazinesi", "TR - Organize Isler Karun Hazinesi (2026) 4K")
        assertSameTitle("Organize İşler: Karun Hazinesi", "4K | ORGANİZE İŞLER KARUN HAZİNESİ")
        assertSameTitle("Kış Uykusu", "KIS UYKUSU")
        assertSameTitle("Işıklar", "Isiklar")
        assertNotEquals(VodTitles.coreKey("Organize İşler"), VodTitles.coreKey("Organize İşler: Karun Hazinesi"))
    }

    @Test
    fun `only a season with a name of its own makes a title`() {
        assertEquals("Organize İşler: Karun Hazinesi", VodTitles.namedSeason("Organize İşler", "Karun Hazinesi"))
        for (numbered in listOf("1. Sezon", "Season 2", "", null)) assertEquals(null, VodTitles.namedSeason("Organize İşler", numbered))
    }

    private fun found(entry: String, vararg names: String, year: Int? = null): Boolean {
        val cores = names.map { VodTitles.coreKey(it) }
        return VodTitles.coreKeys(entry).any { it in cores } && VodTitles.isNamedAs(entry, year, cores)
    }

    @Test
    fun `a provider title holding two names is found by the first`() {
        val show = arrayOf("Harry Potter", "Harry Potter ve Felsefe Taşı")
        assertTrue(found("Harry Potter ve Felsefe Taşı (Harry Potter) [4K]", *show))
        assertTrue(found("Harry Potter / Harry Potter ve Felsefe Taşı (2026) 4K", *show, year = 2026))
        assertTrue(found("Dune (Dublaj)", "Dune"))
        assertTrue(found("Dune (Çöl Gezegeni) (2021)", "Dune", year = 2021))
    }

    @Test
    fun `what is in brackets does not make another title match`() {
        assertFalse(found("Dune (Part Two)", "Dune"))
        assertFalse(found("Wizards of Baking (Harry Potter)", "Harry Potter"))
        assertFalse(found("Face/Off", "Face"))
        assertTrue(found("Face/Off", "Face/Off"))
    }
}
