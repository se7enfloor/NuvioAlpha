package com.nuvio.tv.data.iptv

import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.flattenInSearchOrder
import com.nuvio.tv.ui.screens.stream.groupStreamsByProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class VodPlacementTest {
    private fun source(name: String, addon: String = "AIOStreams", height: Int = -1) = Stream(
        name = name, title = null, description = null, url = "http://host/$name", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, behaviorHints = null, addonName = addon, addonLogo = null, qualityValue = height
    )

    private fun copy(name: String, height: Int = -1) = source(name, XtreamVodRepository.GROUP_NAME, height)

    private fun all(vararg groups: List<Stream>) =
        groups.map { AddonStreams(it.first().addonName, null, it) }.flattenInSearchOrder().map { it.name }

    @Test
    fun `iptv copies go below the addons' sources of the same resolution`() {
        assertEquals(
            listOf("a 4K", "b 2160p", "tv 4k", "c 1080p", "tv 1080", "d 720p", "e 4K", "tv ?"),
            all(
                listOf(source("a 4K"), source("b 2160p"), source("c 1080p"), source("d 720p")),
                listOf(source("e 4K", "Other")),
                listOf(copy("tv 4k", 2160), copy("tv 1080", 1080), copy("tv ?"))
            )
        )
    }

    @Test
    fun `a source of unknown resolution does not pull a copy up`() {
        assertEquals(
            listOf("notice", "a 1080p", "tv 1080"),
            all(listOf(source("notice"), source("a 1080p")), listOf(copy("tv 1080", 1080)))
        )
    }

    @Test
    fun `the stream screen keeps copies between the addons' sources`() {
        val streams = listOf(
            AddonStreams("AIOStreams", null, listOf(source("a 1080p"), source("b 720p"))),
            AddonStreams(XtreamVodRepository.GROUP_NAME, null, listOf(copy("tv 4k", 2160), copy("tv 1080", 1080)))
        ).flattenInSearchOrder()
        val shown = groupStreamsByProvider(streams)
        assertEquals(listOf("tv 4k", "a 1080p", "tv 1080", "b 720p"), shown.map { it.name })
        assertEquals(shown, groupStreamsByProvider(shown))
    }

    @Test
    fun `copies that lead the list stay there`() {
        assertEquals(listOf("tv 720", "a 4K"), all(listOf(copy("tv 720", 720)), listOf(source("a 4K"))))
    }
}
