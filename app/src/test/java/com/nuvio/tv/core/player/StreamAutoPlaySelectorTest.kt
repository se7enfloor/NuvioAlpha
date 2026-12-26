package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.pluginBingeGroup
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.StreamDebridCacheStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamAutoPlaySelectorTest {

    @Test
    fun `orderAddonStreams follows installed addon order and leaves plugins last`() {
        val plugin = addonStreams("Plugin")
        val addonB = addonStreams("AddonB")
        val addonA = addonStreams("AddonA")
        val unknown = addonStreams("UnknownPlugin")

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(plugin, addonB, addonA, unknown),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(addonA, addonB, plugin, unknown), ordered)
    }

    @Test
    fun `orderAddonStreams puts the watched addon before installed order and servers`() {
        val server = addonStreams("Server")
        val addonA = addonStreams("AddonA")
        val addonB = addonStreams("AddonB")

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(server, addonA, addonB),
            installedOrder = listOf("AddonA", "AddonB"),
            preferredNames = setOf("Server"),
            firstAddonName = "AddonB"
        )

        assertEquals(listOf(addonB, server, addonA), ordered)
    }

    @Test
    fun `orderAddonStreams keeps the usual order when the watched addon has not answered`() {
        val addonA = addonStreams("AddonA")
        val addonB = addonStreams("AddonB")

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(addonB, addonA),
            installedOrder = listOf("AddonA", "AddonB"),
            firstAddonName = "Missing"
        )

        assertEquals(listOf(addonA, addonB), ordered)
    }

    @Test
    fun `bingeGroup-first selects matching stream before first stream mode`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "1080p",
            bingeGroup = "other-group"
        )
        val preferred = stream(
            addonName = "AddonB",
            url = "https://example.com/preferred.m3u8",
            name = "720p",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, preferred),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(preferred, selected)
    }

    @Test
    fun `falls back to normal mode when no bingeGroup match exists`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "First",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            name = "Second",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "missing-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `bingeGroup-first ignores source and addon plugin filters`() {
        val filteredOutAddonMatch = stream(
            addonName = "AddonFilteredOut",
            url = "https://example.com/addon-match.m3u8",
            bingeGroup = "same-group"
        )
        val allowedPluginMatch = stream(
            addonName = "PluginAllowed",
            url = "https://example.com/plugin-match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(filteredOutAddonMatch, allowedPluginMatch),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ENABLED_PLUGINS_ONLY,
            installedAddonNames = setOf("AddonFilteredOut"),
            selectedAddons = emptySet(),
            selectedPlugins = setOf("PluginAllowed"),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(filteredOutAddonMatch, selected)
    }

    @Test
    fun `regex mode still works when bingeGroup missing or no match`() {
        val nonMatch = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "720p"
        )
        val regexMatch = stream(
            addonName = "AddonB",
            url = "https://example.com/b.m3u8",
            name = "2160p Remux"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(nonMatch, regexMatch),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "2160p|Remux",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "unmatched-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(regexMatch, selected)
    }

    @Test
    fun `blank preferredBingeGroup behaves as disabled`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "   ",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `manual mode auto-selects matching bingeGroup when prefer enabled`() {
        // Binge-group continuity is intentionally allowed in MANUAL mode so
        // next-episode / resume can skip the picker when a group was locked in.
        val matched = stream(
            addonName = "AddonA",
            url = "https://example.com/match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(matched),
            mode = StreamAutoPlayMode.MANUAL,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(matched, selected)
    }

    @Test
    fun `plugin binge group is selected when the autoplay source only allows addons`() {
        val plugin = stream(
            addonName = "ExamplePlugin",
            url = "https://example.com/e6.mkv",
            name = "480p",
            bingeGroup = "local-plugin-example-plugin|480"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(plugin),
            mode = StreamAutoPlayMode.MANUAL,
            regexPattern = "",
            source = StreamAutoPlaySource.INSTALLED_ADDONS_ONLY,
            installedAddonNames = setOf("ExampleAddon"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example-plugin|480",
            preferBingeGroupInSelection = true
        )

        assertEquals(plugin, selected)
    }

    @Test
    fun `plugin binge group selects the played quality instead of the first stream`() {
        val fullHd = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            name = "1080p",
            bingeGroup = "local-plugin-example|1080p"
        )
        val hd = stream(
            addonName = "Example",
            url = "https://example.com/720.m3u8",
            name = "720p",
            bingeGroup = "local-plugin-example|720p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(fullHd, hd),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example|720p",
            preferBingeGroupInSelection = true
        )

        assertEquals(hd, selected)
    }

    @Test
    fun `plugin binge group keeps the source and label when the episode title and host change`() {
        val saved = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-a.example.net/ep1.m3u8",
            name = "ExampleHost",
            title = "Episode 1 Dual Audio",
            quality = "720p"
        )
        val otherLabel = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-b.example.net/ep2.m3u8",
            name = "ExampleHost",
            title = "Episode 2 Original",
            quality = "720p"
        )
        val sameLabel = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-c.example.net/ep2.m3u8",
            name = "ExampleHost",
            title = "Episode 2 Dual Audio",
            quality = "720p"
        )
        val original = stream(
            addonName = "Example",
            url = "https://example.com/original.m3u8",
            bingeGroup = otherLabel
        )
        val dual = stream(
            addonName = "Example",
            url = "https://example.com/dual.m3u8",
            bingeGroup = sameLabel
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(original, dual),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = saved,
            preferBingeGroupInSelection = true
        )

        assertEquals(dual, selected)
    }

    @Test
    fun `a different plugin quality falls back when that variant is missing`() {
        val fullHd = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            bingeGroup = "local-plugin-example|1080p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(fullHd),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example|720p",
            preferBingeGroupInSelection = true
        )

        assertEquals(fullHd, selected)
    }

    @Test
    fun `legacy plugin binge group still matches the same provider`() {
        val other = stream(
            addonName = "Other",
            url = "https://example.com/other.m3u8",
            bingeGroup = "local-plugin-other|1080p"
        )
        val provider = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            bingeGroup = "local-plugin-example|1080p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(other, provider),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example",
            preferBingeGroupInSelection = true
        )

        assertEquals(provider, selected)
    }

    @Test
    fun `addon binge group still matches a torrent while its debrid check is running`() {
        val nextFilename = "Show.S01E02.1080p.mkv"
        val checking = stream(
            addonName = "ExampleAddon",
            name = "1080p",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            bingeGroup = "example-addon|1080p",
            cacheState = StreamDebridCacheState.CHECKING,
            filename = nextFilename
        )
        val otherQuality = stream(
            addonName = "ExampleAddon",
            name = "720p",
            infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            bingeGroup = "example-addon|720p",
            cacheState = StreamDebridCacheState.CACHED,
            filename = "Show.S01E02.720p.mkv"
        )

        val filenameMatches = listOf(otherQuality, checking).filter { candidate ->
            FilenameEpisodeMatcher.matches(candidate.behaviorHints?.filename, nextFilename)
        }
        val selected = StreamAutoPlaySelector.selectEarlyBingeGroupMatch(
            filenameMatches,
            "example-addon|1080p"
        )

        assertEquals(checking, selected)
        assertNull(
            StreamAutoPlaySelector.selectEarlyBingeGroupMatch(
                filenameMatches,
                "example-addon|720p"
            )
        )
    }

    @Test
    fun `first stream skips checking and not cached local debrid streams`() {
        val checking = stream(
            addonName = "AddonA",
            name = "Checking",
            infoHash = "abc123",
            cacheState = StreamDebridCacheState.CHECKING
        )
        val notCached = stream(
            addonName = "AddonA",
            name = "Not cached",
            infoHash = "def456",
            cacheState = StreamDebridCacheState.NOT_CACHED
        )
        val unknown = stream(
            addonName = "AddonA",
            name = "Unknown",
            infoHash = "unknown",
            cacheState = StreamDebridCacheState.UNKNOWN
        )
        val cached = stream(
            addonName = "AddonA",
            name = "Cached",
            infoHash = "ghi789",
            cacheState = StreamDebridCacheState.CACHED
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(checking, notCached, unknown, cached),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(cached, selected)
    }

    @Test
    fun `first stream selects a nuvio app link`() {
        val link = stream(addonName = "AddonA", name = "Open details", externalUrl = "nuvio://tmdb/movie/603")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(link),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(link, selected)
    }

    @Test
    fun `first stream selects a stream that only has a YouTube id`() {
        // The two streams an addon such as Newsio returns for a YouTube video: the bare ytId,
        // then the watch page as an external link.
        val youTube = stream(addonName = "AddonA", name = "Play video in app", ytId = "dQw4w9WgXcQ")
        val watchPage = stream(
            addonName = "AddonA",
            name = "Open in YouTube app",
            externalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(youTube, watchPage),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) {
            assertEquals(youTube, selected)
        } else {
            // Without in-app playback the video would open externally, like the watch page.
            assertNull(selected)
        }
    }

    @Test
    fun `first stream skips a blank YouTube id`() {
        val blank = stream(addonName = "AddonA", name = "Blank", ytId = "  ")
        val direct = stream(addonName = "AddonA", url = "https://example.com/direct.m3u8")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(blank, direct),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(direct, selected)
    }

    @Test
    fun `regex mode selects a matching stream that only has a YouTube id`() {
        val direct = stream(addonName = "AddonA", url = "https://example.com/direct.m3u8", name = "Mirror")
        val youTube = stream(addonName = "AddonA", name = "YouTube", ytId = "dQw4w9WgXcQ")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(direct, youTube),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "youtube",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) {
            assertEquals(youTube, selected)
        } else {
            assertNull(selected)
        }
    }

    @Test
    fun `orderAddonStreams keeps cached local torrent groups in installed addon order`() {
        val regular = addonStreams(
            "AddonA",
            stream(
                addonName = "AddonA",
                url = "https://example.com/regular.m3u8"
            )
        )
        val cachedDebrid = addonStreams(
            "AddonB",
            stream(
                addonName = "AddonB",
                infoHash = "abc123",
                cacheState = StreamDebridCacheState.CACHED
            )
        )

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(regular, cachedDebrid),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(regular, cachedDebrid), ordered)
    }

    @Test
    fun `built-in Usenet is an addon source for the auto-play scope`() {
        val usenet = stream(addonName = com.nuvio.tv.core.usenet.BuiltInUsenetService.GROUP_NAME, name = "4K • Usenet • A")
            .copy(nzbUrl = "https://indexer.test/nzb/1", servers = listOf("nntps://news.test:563/20"))
        val plugin = stream(addonName = "Plugin", url = "https://example.com/plugin.m3u8")
        fun select(source: StreamAutoPlaySource, addons: Set<String> = emptySet(), plugins: Set<String> = emptySet()) =
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(usenet, plugin),
                mode = StreamAutoPlayMode.FIRST_STREAM,
                regexPattern = "",
                source = source,
                installedAddonNames = setOf("AddonA"),
                selectedAddons = addons,
                selectedPlugins = plugins
            )
        assertEquals(usenet, select(StreamAutoPlaySource.INSTALLED_ADDONS_ONLY))
        if (AppFeaturePolicy.pluginsEnabled) {
            assertEquals(plugin, select(StreamAutoPlaySource.ENABLED_PLUGINS_ONLY))
        }
        // Allowed like an addon; a plugin selection no longer leaves it out.
        assertEquals(plugin, select(StreamAutoPlaySource.ALL_SOURCES, addons = setOf("AddonA")))
        assertEquals(usenet, select(StreamAutoPlaySource.ALL_SOURCES,
            addons = setOf(com.nuvio.tv.core.usenet.BuiltInUsenetService.GROUP_NAME), plugins = setOf("Other")))
    }

    private val iptvName = com.nuvio.tv.data.iptv.XtreamVodRepository.GROUP_NAME

    private fun selectWithIptv(
        streams: List<Stream>,
        mode: StreamAutoPlayMode,
        regex: String = "",
        source: StreamAutoPlaySource = StreamAutoPlaySource.ALL_SOURCES,
        iptvMayFillIn: Boolean = true,
        iptvAllowed: Boolean = true,
        carryOn: String? = null
    ) = StreamAutoPlaySelector.selectAutoPlayStream(
        streams = streams,
        mode = mode,
        regexPattern = regex,
        source = source,
        installedAddonNames = setOf("AddonA"),
        selectedAddons = emptySet(),
        selectedPlugins = emptySet(),
        iptvMayFillIn = iptvMayFillIn,
        iptvAllowed = iptvAllowed,
        preferredBingeGroup = carryOn,
        preferBingeGroupInSelection = carryOn != null
    )

    @Test
    fun `iptv is picked when it is the only source, whatever the regex says`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/movie/1.mkv", name = "Movie")
        assertEquals(iptv, selectWithIptv(listOf(iptv), StreamAutoPlayMode.FIRST_STREAM))
        assertEquals(iptv, selectWithIptv(listOf(iptv), StreamAutoPlayMode.REGEX_MATCH, regex = "2160p"))
        assertNull(selectWithIptv(listOf(iptv), StreamAutoPlayMode.MANUAL))
    }

    @Test
    fun `iptv is not picked over another source that plays`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/movie/1.mkv", name = "Movie 1080p")
        val addon = stream(addonName = "AddonA", url = "https://example.com/a.mkv", name = "Movie 720p")
        assertEquals(addon, selectWithIptv(listOf(iptv, addon), StreamAutoPlayMode.FIRST_STREAM))
        assertEquals(addon, selectWithIptv(listOf(iptv, addon), StreamAutoPlayMode.REGEX_MATCH, regex = "720p"))
        // The regex rules out what there is: the list opens, as without IPTV.
        assertNull(selectWithIptv(listOf(iptv, addon), StreamAutoPlayMode.REGEX_MATCH, regex = "1080p"))
    }

    @Test
    fun `iptv fills in for sources that do not play, not for ones still being checked`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/movie/1.mkv", name = "Movie")
        val webPage = stream(addonName = "AddonA", name = "Error", externalUrl = "https://example.com/error")
        val notCached = stream(addonName = "AddonA", infoHash = "abc", cacheState = StreamDebridCacheState.NOT_CACHED)
        val checking = stream(addonName = "AddonA", infoHash = "def", cacheState = StreamDebridCacheState.CHECKING)
        for (mode in listOf(StreamAutoPlayMode.FIRST_STREAM, StreamAutoPlayMode.REGEX_MATCH)) {
            assertEquals(iptv, selectWithIptv(listOf(webPage, notCached, iptv), mode, regex = "2160p"))
            assertNull(selectWithIptv(listOf(checking, iptv), mode, regex = "2160p"))
        }
    }

    @Test
    fun `iptv waits for the other sources and stays out of an addons only scope`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/movie/1.mkv", name = "Movie")
        assertNull(selectWithIptv(listOf(iptv), StreamAutoPlayMode.FIRST_STREAM, iptvMayFillIn = false))
        assertNull(selectWithIptv(listOf(iptv), StreamAutoPlayMode.FIRST_STREAM, source = StreamAutoPlaySource.INSTALLED_ADDONS_ONLY))
    }

    @Test
    fun `iptv that is not allowed never starts by itself, but a show watched from it goes on`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/series/1.mkv", name = "Show 1080p", bingeGroup = "iptv-1")
        val addon = stream(addonName = "AddonA", url = "https://example.com/a.mkv", name = "Show 720p")
        for (mode in listOf(StreamAutoPlayMode.FIRST_STREAM, StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlayMode.RECOMMENDED)) {
            assertEquals(iptv, selectWithIptv(listOf(iptv), mode, regex = "720p"))
            assertNull(selectWithIptv(listOf(iptv), mode, regex = "720p", iptvAllowed = false))
            assertEquals(addon, selectWithIptv(listOf(iptv, addon), mode, regex = "720p", iptvAllowed = false))
        }
        assertEquals(
            iptv,
            selectWithIptv(listOf(addon, iptv), StreamAutoPlayMode.FIRST_STREAM, iptvAllowed = false, carryOn = "iptv-1")
        )
    }

    @Test
    fun `iptv is allowed with all addons or when picked among them`() {
        fun allowed(vararg picked: String) = com.nuvio.tv.data.local.PlayerSettings(streamAutoPlaySelectedAddons = picked.toSet()).streamAutoPlayIptvAllowed
        assertTrue(allowed())
        assertTrue(allowed(iptvName))
        assertTrue(allowed("AddonA", iptvName))
        assertEquals(false, allowed("AddonA"))
    }

    @Test
    fun `with only iptv picked the addons stay out, except in a scope without iptv`() {
        val iptv = stream(addonName = iptvName, url = "http://line.example/movie/1.mkv", name = "Movie")
        val addon = stream(addonName = "AddonA", url = "https://a.example/1.mkv", name = "Movie 1080p")
        fun pick(source: StreamAutoPlaySource) = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(addon, iptv),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = source,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = setOf(iptvName),
            selectedPlugins = emptySet()
        )
        assertEquals(iptv, pick(StreamAutoPlaySource.ALL_SOURCES))
        assertEquals(addon, pick(StreamAutoPlaySource.INSTALLED_ADDONS_ONLY))
    }

    @Test
    fun `an iptv avi copy comes after the other iptv copies, but still plays when it is all there is`() {
        val avi = stream(addonName = iptvName, url = "http://line.example/movie/1.avi", name = "Movie 1080p", bingeGroup = "iptv-1")
        val mkv = stream(addonName = iptvName, url = "http://line.example/movie/2.mkv", name = "Movie 720p", bingeGroup = "iptv-1")
        for (mode in listOf(StreamAutoPlayMode.FIRST_STREAM, StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlayMode.RECOMMENDED)) {
            assertEquals(mkv, selectWithIptv(listOf(avi, mkv), mode))
            assertEquals(avi, selectWithIptv(listOf(avi), mode))
        }
        assertEquals(mkv, StreamAutoPlaySelector.selectBingeGroupMatch(listOf(avi, mkv), "iptv-1"))
        // An addon's .avi keeps its place.
        val addonAvi = stream(addonName = "AddonA", url = "https://example.com/a.avi", name = "A")
        val addonMkv = stream(addonName = "AddonA", url = "https://example.com/b.mkv", name = "B")
        assertEquals(addonAvi, selectWithIptv(listOf(addonAvi, addonMkv), StreamAutoPlayMode.FIRST_STREAM))
    }

    @Test
    fun `recommended takes an iptv copy only for a measured higher resolution`() {
        fun iptv(name: String, measured: Int?) =
            stream(addonName = iptvName, url = "http://line.example/movie/$name.mkv", name = name).copy(verifiedHeight = measured)
        val addon = stream(addonName = "AddonA", url = "https://example.com/a.mkv", name = "Movie 720p")
        fun pick(vararg streams: Stream, allowed: Boolean = true) =
            selectWithIptv(streams.toList(), StreamAutoPlayMode.RECOMMENDED, iptvAllowed = allowed)
        val better = iptv("Movie", 1080)
        assertEquals(better, pick(addon, better))
        assertEquals(addon, pick(addon, better, allowed = false))
        assertEquals(addon, pick(addon, iptv("Movie", 720)))
        // What only the name claims does not count, nor does it when the file says otherwise.
        assertEquals(addon, pick(addon, iptv("Movie 1080p", null)))
        assertEquals(addon, pick(addon, iptv("Movie 1080p", 720)))
        // The other modes still turn to IPTV only when nothing else plays.
        assertEquals(addon, selectWithIptv(listOf(better, addon), StreamAutoPlayMode.FIRST_STREAM))
        // Once a provider copy failed to open, the addon's source is next.
        val settings = com.nuvio.tv.data.local.PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.RECOMMENDED)
        val next = com.nuvio.tv.ui.screens.player.nextSourceFallbackCandidate(
            listOf(better, addon), settings, setOf("AddonA"), triedKeys = emptySet(), failedAddonName = iptvName, failedInfoHash = null
        )
        assertEquals(addon, next)
        assertTrue(settings.fallsBackFrom(iptvName))
        assertFalse(settings.fallsBackFrom("AddonA"))
    }

    private fun stream(
        addonName: String,
        url: String? = null,
        name: String? = null,
        bingeGroup: String? = null,
        infoHash: String? = null,
        cacheState: StreamDebridCacheState? = null,
        ytId: String? = null,
        externalUrl: String? = null,
        filename: String? = null
    ): Stream = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = ytId,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = externalUrl,
        behaviorHints = StreamBehaviorHints(
            notWebReady = null,
            bingeGroup = bingeGroup,
            countryWhitelist = null,
            proxyHeaders = null,
            filename = filename
        ),
        addonName = addonName,
        addonLogo = null,
        debridCacheStatus = cacheState?.let {
            StreamDebridCacheStatus(
                providerId = "torbox",
                providerName = "Torbox",
                state = it
            )
        }
    )

    private fun addonStreams(
        addonName: String,
        vararg streams: Stream
    ): AddonStreams = AddonStreams(
        addonName = addonName,
        addonLogo = null,
        streams = streams.toList()
    )
}
