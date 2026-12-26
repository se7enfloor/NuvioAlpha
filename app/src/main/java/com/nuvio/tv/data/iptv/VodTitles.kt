// Ported from Nuvio One (github.com/zoga2o3-ops/Nuvio-One, GPL-3.0), livetv/ondemand/OnDemandDatabase.kt
// (its title helpers): provider titles cleaned for matching against TMDB titles.
package com.nuvio.tv.data.iptv

internal object VodTitles {
    /** Lower case, letters and digits only, with years and quality tags taken out. */
    fun normalize(s: String): String = normalizeWords(s).joinToString("")

    private val PREFIX = Regex("""^(\[[^\]]*\]|\|[^|]*\||[A-Z]{2,4}\s*[-|:]\s+)+""")
    // Built once: building a pattern is slow, and these run for every title on screen.
    private val YEAR_IN_BRACKETS_TRAIL = Regex("""\s*\((19|20)\d{2}\)""")
    private val YEAR_AT_END = Regex("""\s*[-|]\s*(19|20)\d{2}\s*$""")
    private val QUALITY_AT_END = Regex("""(?i)\s*[\[(]?\b(4k|uhd|fhd|hd|sd|1080p|720p|2160p|hdr|multi|multi-?sub|vostfr|dub|sub)\b[\])]?\s*$""")
    private val YEAR_WORD = Regex("""(19|20)\d{2}""")
    private val YEAR_ANYWHERE = Regex("""\b(19|20)\d{2}\b""")
    private val YEAR_IN_BRACKETS = Regex("""\((19|20)\d{2}\)""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    /** Cleaned titles already worked out, by provider title (the same names come up again and again). */
    private val displayTitles = BoundedCache(5_000)
    private val NOISE = Regex("""\b(4k|uhd|fhd|hd|sd|1080p|720p|2160p|multi|sub|dub|vostfr)\b""")

    /**
     * The title without the provider's decorations: language / country / service tags in
     * front ("EN - ", "|EN| ", "[US] ", "NF - "), a year in brackets, and quality tags.
     * "EN  - Coyote vs. Acme (2026) 4K" becomes "Coyote vs. Acme".
     */
    /** Every provider's learned title tags, lower case. */
    @Volatile var knownPrefixes: Set<String> = emptySet()
        set(value) { field = value; displayTitles.clear() }

    private val SEGMENT = Regex("""^\s*(.{1,30}?)\s*(?:\s[-–—|]\s|\s?\|\s?|:\s)""")

    /** The bit before the first separator, lower case, or null. */
    internal fun leadingSegment(name: String): String? =
        SEGMENT.find(name)?.groupValues?.get(1)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /**
     * Looks like a provider tag even without learning it: one short "word" (no spaces),
     * mostly capitals, digits or symbols, like "4K-D+", "4k-NF", "EN", "NF", "UHD-DV".
     * Real titles ("Spider-Man", "Mission: Impossible") don't fit.
     */
    private fun looksLikeTag(segment: String): Boolean {
        val t = segment.trim()
        if (t.length !in 2..12 || t.any { it.isWhitespace() }) return false
        if (t.all { it.isDigit() }) return false // "2001 - A Space Odyssey"
        val upper = t.count { it.isUpperCase() }
        val lower = t.count { it.isLowerCase() }
        return upper >= lower && t.any { it.isLetterOrDigit() }
    }

    private fun stripTags(s: String): String {
        var out = s.trim()
        repeat(3) {
            val m = SEGMENT.find(out) ?: return out
            val seg = m.groupValues[1].trim()
            if (seg.lowercase() in knownPrefixes || looksLikeTag(seg)) {
                val rest = out.substring(m.range.last + 1).trim()
                if (rest.isBlank()) return out
                out = rest
            } else return out
        }
        return out
    }

    fun displayTitle(s: String): String {
        displayTitles[s]?.let { return it }
        return cleanTitle(s).also { displayTitles[s] = it }
    }

    /**
     * Names written with dots instead of spaces, the way file names often are
     * ("EN-TOP -181.Mad.Max.Fury.Road.2015"): spaces back, a "TOP -181" list number in
     * front and the year at the end taken off, so it reads "Mad Max Fury Road" (the year is
     * still used for sorting). Other names are left as they are.
     */
    private fun undotted(s: String): String {
        if (DOTTED_WORDS.findAll(s).count() < 2 || s.count { it == ' ' } > s.count { it == '.' }) return s
        var t = s.replace(DOT_BETWEEN, " ").trim()
        t = t.replace(TOP_LIST_NUMBER, "").trim()
        val y = TRAILING_BARE_YEAR.find(t)
        if (y != null && t.substring(0, y.range.first).any { it.isLetter() }) t = t.substring(0, y.range.first).trim()
        return t.ifBlank { s }
    }
    private val DOTTED_WORDS = Regex("""[\p{L}\p{N}]\.[\p{L}]""")
    private val DOT_BETWEEN = Regex("""(?<=[\p{L}\p{N}])\.(?=[\p{L}\p{N}])""")
    private val TOP_LIST_NUMBER = Regex("""(?i)^\s*(?:[a-z]{2,4}\s*-\s*)?top\s*[-#]?\s*\d{0,4}\s*[-.:)]?\s*""")
    private val TRAILING_BARE_YEAR = Regex("""\s(?:19|20)\d{2}\s*$""")

    private fun cleanTitle(raw: String): String {
        val s = undotted(raw)
        var t = stripTags(s).replace(PREFIX, "")
            .replace(YEAR_IN_BRACKETS_TRAIL, "")
            .replace(YEAR_AT_END, "")
            .replace(QUALITY_AT_END, "")
            .trim()
        // More of the decorations other IPTV apps take off (OwnTV's title cleaner): flags,
        // tags in brackets ("[MULTI-SUB]", "(VOSTFR)"), release words anywhere ("WEB-DL",
        // "x265", "5.1"), and a capital language tag at the very end ("Movie FR").
        // Never down to nothing.
        val before = t
        t = t.replace(EMOJI_FLAG, " ")
            .replace(BRACKET_TAG) { m -> if (RELEASE_WORDS.containsMatchIn(m.value) || SHORT_CAPS.matches(m.value)) " " else m.value }
            .replace(RELEASE_WORDS, " ")
            .replace(TRAILING_LANG_TAG, "")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trim('-', '–', '—', '|', ':', '.', '_', ' ')
        if (t.isBlank() || t.none { it.isLetterOrDigit() }) t = before
        return t.ifBlank { s.trim() }
    }

    private val EMOJI_FLAG = Regex("[\\x{1F1E6}-\\x{1F1FF}]")
    private val BRACKET_TAG = Regex("""[\[{(][^\[\]{}()]*[\]})]""")
    private val SHORT_CAPS = Regex("""[\[{(]\s*[A-Z]{2,4}\s*[\]})]""")
    private val RELEASE_WORDS = Regex(
        "(?i)\\b(uhd|fhd|hevc|h\\.?265|h\\.?264|x265|x264|hdr10\\+?|hdr|dolby\\s+vision|atmos|" +
            "multi[- ]?subs?|multisub|dual[- ]?audio|remux|web[- ]?dl|webrip|bluray|blu-ray|bdrip|dvdrip|hdrip|" +
            "vostfr|vost|subbed|dubbed|dublado|legendado|truefrench|hdlight|" +
            "10bit|8bit|60fps|50fps|aac|e?ac3|dts|ddp|[257]\\.1|hdtc|hdcam|camrip|1080p|720p|2160p|480p)\\b"
    )
    private val TRAILING_LANG_TAG = Regex("""\s+(?:FR|EN|DE|ES|PT|NL|PL|TR|AR|RU|LAT|SUB|DUB|MULTI)$""")
    private val MULTI_SPACE = Regex("""\s{2,}""")

    private val TRAILING_EXTRA = setOf("uk", "us", "usa", "au", "aus", "ca", "nz", "ie", "gb", "de", "fr", "es", "it", "nl")

    private val ACCENT = Regex("""\p{Mn}+""")

    /** Accents taken off and the dotless ı written i: providers write "İşler" as "Isler" as often as not. */
    private fun plainLetters(s: String): String {
        if (s.all { it.code < 128 }) return s
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(ACCENT, "").replace('ı', 'i')
    }

    /**
     * "Organize İşler: Karun Hazinesi", the way providers list a season with a name of its own as a series.
     * Null for a season that is only numbered.
     */
    fun namedSeason(show: String, season: String?): String? =
        season?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isDigit) }?.let { "$show: $it" }

    /**
     * The core of a title for loose matching: cleaned of provider tags, with a trailing year
     * or country tag dropped. "EN - Big Brother UK 2023" and "Big Brother (2023)" both
     * become "bigbrother" (the year is then compared separately).
     */
    fun coreKey(name: String): String {
        val words = normalizeWords(plainLetters(displayTitle(name))).toMutableList()
        while (words.size > 1) {
            val last = words.last()
            if (last in TRAILING_EXTRA || YEAR_WORD.matches(last)) words.removeAt(words.lastIndex) else break
        }
        return words.joinToString("")
    }

    private val ROUND_BRACKETS = Regex("""\(([^()]*)\)""")
    private val BETWEEN_NAMES = Regex("""\s+/\s+""")
    private val VERSION_NOTE = Regex("""dublaj|altyaz|turkce|seslendirme""")

    /** The names a provider gave a title at once: "Name (Other name)", "Name / Other name". */
    private class Names(val main: List<String>, val inBrackets: List<String>)

    private fun namesIn(name: String): Names? {
        if ('(' !in name && '/' !in name) return null
        val title = displayTitle(name)
        val bracketed = ROUND_BRACKETS.findAll(title).map { coreKey(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()
        val main = title.replace(ROUND_BRACKETS, " ").split(BETWEEN_NAMES).map { coreKey(it) }.filter { it.length >= 2 }
        return if (main.isEmpty() || (main.size == 1 && bracketed.isEmpty())) null else Names(main, bracketed)
    }

    /**
     * Every core a provider title is found by: the whole, and each name when it holds more than one.
     * "Harry Potter ve Felsefe Taşı (Harry Potter)" is also found without what is in brackets,
     * never by the brackets alone. What is found is still to pass [isNamedAs].
     */
    fun coreKeys(name: String): List<String> =
        (listOf(coreKey(name)) + namesIn(name)?.main.orEmpty()).distinct()

    /**
     * Whether a provider title found by one of its names is the title called [cores]. With no [year] to tell
     * them apart, its other names have to be the title's too: "Dune (Part Two)" is not "Dune".
     */
    fun isNamedAs(name: String, year: Int?, cores: Collection<String>): Boolean {
        if (year != null || coreKey(name) in cores) return true
        val names = namesIn(name) ?: return true
        return (names.main + names.inBrackets).all { it in cores || VERSION_NOTE.containsMatchIn(it) }
    }

    /** A year in a provider title ("Big Brother UK 2023"), if any. */
    fun yearInTitle(name: String): Int? = YEAR_ANYWHERE.findAll(name).lastOrNull()?.value?.toIntOrNull()

    /** Release years that may be the same title's: a year apart at most, or one of them unknown. */
    fun yearsMatch(a: Int?, b: Int?): Boolean = a == null || b == null || kotlin.math.abs(a - b) <= 1

    /** The latest believable release year (next year, for titles listed early). */
    fun latestYear(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1

    /**
     * A title's release year from its name, for sorting: only a year the provider added to
     * the name, in brackets ("Movie (2018)") or at the end ("Movie - 2018", "Movie 2018").
     * A number that's part of the title ("2038 Origin Unknown", "1917", "2001: A Space
     * Odyssey") isn't one, and neither is a year still to come.
     */
    fun releaseYearInName(name: String): Int? {
        val latest = latestYear()
        YEAR_IN_BRACKETS.findAll(name).lastOrNull()?.value?.trim('(', ')')?.toIntOrNull()
            ?.takeIf { it <= latest }?.let { return it }
        // At the end, after the title (quality tags like "4K" or "1080p" set aside).
        var rest = name.trim()
        repeat(3) { rest = rest.replace(QUALITY_AT_END, "").trim() }
        val m = TRAILING_YEAR.find(rest) ?: return null
        val before = rest.substring(0, m.range.first).trim()
        // Something has to come before it (a title that's only a year is a title).
        if (before.none { it.isLetter() }) return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it <= latest }
    }

    private val TRAILING_YEAR = Regex("""(?:^|[\s\-|:,.])((?:19|20)\d{2})\s*$""")

    fun normalizeWords(s: String): List<String> =
        s.replace(PREFIX, "")
            .replace(YEAR_IN_BRACKETS, " ")
            .lowercase()
            .replace(NOISE, " ")
            .split(NON_WORD)
            .filter { it.isNotBlank() }

    /** A small least-recently-used map, safe to share between threads. */
    private class BoundedCache(private val max: Int) {
        private val map = object : LinkedHashMap<String, String>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > max
        }

        @Synchronized
        operator fun get(key: String): String? = map[key]

        @Synchronized
        operator fun set(key: String, value: String) {
            map[key] = value
        }

        @Synchronized
        fun clear() = map.clear()
    }
}
