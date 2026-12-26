package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.usenet.BuiltInUsenetService
import com.nuvio.tv.data.iptv.XtreamVodRepository
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.indexOfPluginBingeMatch
import com.nuvio.tv.domain.model.scraperIdFromPluginBingeGroup

object StreamAutoPlaySelector {
    fun orderAddonStreams(
        streams: List<AddonStreams>,
        installedOrder: List<String>,
        preferredNames: Set<String> = emptySet(),
        firstAddonName: String? = null
    ): List<AddonStreams> {
        if (streams.isEmpty()) return streams
        // The addon being watched goes ahead of every other source, servers and debrid included.
        if (!firstAddonName.isNullOrBlank()) {
            val (first, rest) = streams.partition { isFromAddon(it, firstAddonName) }
            if (first.isNotEmpty()) return first + orderAddonStreams(rest, installedOrder, preferredNames)
        }
        // IPTV fork: the provider copies' group goes where it is set in the IPTV settings
        // (first, after the first addon, or last), not wherever the addon order would put it.
        val iptv = streams.firstOrNull { it.addonName == XtreamVodRepository.GROUP_NAME }
        if (iptv != null) {
            return XtreamVodRepository.placeGroup(
                orderAddonStreams(streams.filter { it !== iptv }, installedOrder, preferredNames),
                iptv
            )
        }
        if (preferredNames.isNotEmpty()) {
            val (preferred, rest) = streams.partition { it.addonName in preferredNames }
            return preferred + orderAddonStreams(rest, installedOrder)
        }

        val addonRankByName = HashMap<String, Int>(installedOrder.size)
        installedOrder.forEachIndexed { index, addonName ->
            if (addonName !in addonRankByName) {
                addonRankByName[addonName] = index
            }
        }

        val (directDebridEntries, remainingEntries) = streams.partition {
            it.streams.any { stream -> stream.isDirectDebrid() }
        }
        if (installedOrder.isEmpty()) return directDebridEntries + remainingEntries
        fun orderName(group: AddonStreams): String =
            if (group.streams.isNotEmpty() && group.streams.all { it.builtInUsenetRank != null }) {
                BuiltInUsenetService.GROUP_NAME
            } else group.addonName
        val (addonEntries, pluginEntries) = remainingEntries.partition { orderName(it) in addonRankByName }
        val orderedAddons = addonEntries.sortedBy { addonRankByName.getValue(orderName(it)) }
        return directDebridEntries + orderedAddons + pluginEntries
    }

    fun isFromAddon(group: AddonStreams, name: String): Boolean =
        group.addonName == name || group.streams.any { it.addonName == name }

    /** IPTV fork: old provider copies in .avi often do not open, so another copy goes first. */
    private fun isIptvAvi(stream: Stream): Boolean =
        stream.addonName == XtreamVodRepository.GROUP_NAME &&
            stream.getStreamUrl()?.substringBefore('?')?.endsWith(".avi", ignoreCase = true) == true

    private fun List<Stream>.firstBeforeAvi(): Stream? = firstOrNull { !isIptvAvi(it) } ?: firstOrNull()

    private fun isPlayable(stream: Stream): Boolean {
        // External URL streams (e.g. error pages, web links) are not playable,
        // except nuvio:// links, which open a page inside Nuvio.
        if (stream.isExternal()) return stream.externalUrl?.startsWith("nuvio://", ignoreCase = true) == true
        if (stream.serverTarget != null) return true
        // Streams with a direct URL are always playable regardless of debrid cache status.
        if (stream.getStreamUrl() != null) return true
        when (stream.debridCacheStatus?.state) {
            StreamDebridCacheState.CHECKING,
            StreamDebridCacheState.NOT_CACHED,
            StreamDebridCacheState.UNKNOWN -> return false
            StreamDebridCacheState.CACHED,
            null -> Unit
        }
        return stream.isTorrent() ||
            stream.isDirectDebrid() ||
            stream.isUsenet() ||
            // A YouTube id is resolved to a playable URL on the device when the stream is played.
            // Builds without in-app YouTube playback open the watch page instead, an external link.
            (AppFeaturePolicy.youTubeTrailerPlaybackEnabled && stream.youTubeIdToResolve() != null)
    }

    /**
     * Exact binge group for addons. For a local plugin, the stream whose identity tokens
     * still match after the next episode's own shared words are removed.
     * Only playable streams are considered, matching the autoplay selector.
     */
    fun selectBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val playableStreams = streams.filter { !it.isExternal() && isPlayable(it) }
        if (playableStreams.isEmpty()) return null

        val exact = playableStreams.filter { it.behaviorHints?.bingeGroup == targetBingeGroup }.firstBeforeAvi()
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null

        val index = indexOfPluginBingeMatch(
            targetBingeGroup,
            playableStreams.map { it.behaviorHints?.bingeGroup }
        )
        return index?.let { playableStreams[it] }
    }

    /**
     * Filename and info-hash binge matches run as soon as a stream arrives, before a
     * torrent's debrid check finishes. Addon groups stay an exact string and are not
     * required to be playable yet. Plugin groups fall back to identity tokens, and
     * that fallback only considers streams that are already playable.
     */
    fun selectEarlyBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val visible = streams.filter { !it.isExternal() }
        val exact = visible.filter { it.behaviorHints?.bingeGroup == targetBingeGroup }.firstBeforeAvi()
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null
        return selectBingeGroupMatch(visible, targetBingeGroup)
    }

    /**
     * Whether [release], the one the show was watched from so far, should wait for the full list:
     * it just failed to open, or the recommended source may turn out to be in a higher resolution.
     */
    fun mayGiveWay(release: Stream, mode: StreamAutoPlayMode, isEpisode: Boolean): Boolean =
        mode == StreamAutoPlayMode.RECOMMENDED &&
            (FailedSources.contains(release) || (isEpisode && RecommendedSource.canBeBeaten(release)))

    fun selectAutoPlayStream(
        streams: List<Stream>,
        mode: StreamAutoPlayMode,
        regexPattern: String,
        source: StreamAutoPlaySource,
        installedAddonNames: Set<String>,
        selectedAddons: Set<String>,
        selectedPlugins: Set<String>,
        preferredBingeGroup: String? = null,
        preferBingeGroupInSelection: Boolean = false,
        bingeGroupOnly: Boolean = false,
        isEpisode: Boolean = false,
        /** Of the film or episode, to tell what a file asks of the connection. */
        runtimeMinutes: Int? = null,
        /**
         * Whether "first source" and "regex" may take a provider copy (IPTV) when nothing else plays.
         * False while other sources may still answer.
         */
        iptvMayFillIn: Boolean = true,
        /**
         * Whether the user lets auto-play start a provider copy at all. A show already watched from the
         * provider still goes on, as the addon and plugin selections do not limit that either.
         */
        iptvAllowed: Boolean = true,
        /** Whether a provider copy may beat the other sources in the recommended mode, not just stand in. */
        iptvMayCompete: Boolean = true
    ): Stream? {
        if (streams.isEmpty()) return null

        val effectiveSource = if (!AppFeaturePolicy.pluginsEnabled && source == StreamAutoPlaySource.ENABLED_PLUGINS_ONLY) {
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY
        } else {
            source
        }

        // Built-in Usenet is a source the user set up like an addon, not a plugin.
        fun sourceName(stream: Stream) =
            if (stream.builtInUsenetRank != null) BuiltInUsenetService.GROUP_NAME else stream.addonName
        fun isAddonStream(stream: Stream) =
            sourceName(stream) in installedAddonNames || sourceName(stream) == BuiltInUsenetService.GROUP_NAME
        val sourceScopedStreams = when (effectiveSource) {
            // IPTV fork: a provider copy is picked only to carry on a show already watched from
            // the provider (the binge-group match below), or when there is nothing else to play.
            StreamAutoPlaySource.ALL_SOURCES -> streams.filter { it.addonName != XtreamVodRepository.GROUP_NAME }
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY -> streams.filter { it.serverTarget != null || isAddonStream(it) }
            StreamAutoPlaySource.ENABLED_PLUGINS_ONLY -> streams.filter { !isAddonStream(it) }
        }
        // IPTV fork: IPTV is picked among the addons, but has no part in a narrower scope.
        val allowedAddons = if (effectiveSource == StreamAutoPlaySource.ALL_SOURCES) {
            selectedAddons
        } else {
            selectedAddons - XtreamVodRepository.GROUP_NAME
        }
        val candidateStreams = sourceScopedStreams.filter { stream ->
            if (stream.serverTarget != null) {
                true
            } else if (isAddonStream(stream)) {
                allowedAddons.isEmpty() || sourceName(stream) in allowedAddons
            } else {
                selectedPlugins.isEmpty() || stream.addonName in selectedPlugins
            }
        }
        // Binge group matching takes priority over mode and source filters — even in MANUAL mode,
        // a persisted binge group should auto-play without showing the picker.
        // Search ALL streams, not just candidateStreams, since binge group reuse should
        // not be limited by autoplay source/addon selection filters. An installed-addons-only
        // filter would otherwise drop a plugin result set and open the sidebar.
        val targetBingeGroup = preferredBingeGroup?.trim().orEmpty()
        var releaseSoFar: Stream? = null
        if (preferBingeGroupInSelection && targetBingeGroup.isNotEmpty()) {
            val bingeGroupMatch = selectBingeGroupMatch(streams, targetBingeGroup)
            if (bingeGroupMatch != null) {
                if (!mayGiveWay(bingeGroupMatch, mode, isEpisode)) return bingeGroupMatch
                releaseSoFar = bingeGroupMatch
            }
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return null
        }

        if (bingeGroupOnly) return null

        if (mode == StreamAutoPlayMode.RECOMMENDED) {
            fun recommend(from: List<Stream>) = RecommendedSource.pick(
                from, isEpisode, targetBingeGroup, runtimeMinutes = runtimeMinutes
            ) {
                !it.isExternal() && it.youTubeIdToResolve() == null && isPlayable(it)
            }
            val best = releaseSoFar?.let {
                RecommendedSource.releaseOrBetter(it, recommend(candidateStreams), runtimeMinutes)
            } ?: recommend(candidateStreams)
            // IPTV fork: a provider copy when nothing else fits, or when its measured picture is better.
            if (!iptvAllowed || effectiveSource != StreamAutoPlaySource.ALL_SOURCES) return best
            val (avi, copies) = streams.filter { it.addonName == XtreamVodRepository.GROUP_NAME }
                .partition(::isIptvAvi)
            if (best == null) return recommend(copies) ?: recommend(avi)
            if (!iptvMayCompete || best.addonName == XtreamVodRepository.GROUP_NAME) return best
            return recommend(copies.filter { it.verifiedHeight != null })
                ?.takeIf { RecommendedSource.iptvWins(it, best, runtimeMinutes) }
                ?: best
        }

        if (mode == StreamAutoPlayMode.MANUAL) return null

        // IPTV fork: with no other source to play, the provider's copy, whatever the regex says (its
        // names rarely tell the quality). A torrent still being checked counts as a source.
        if (iptvAllowed && iptvMayFillIn && effectiveSource == StreamAutoPlaySource.ALL_SOURCES &&
            candidateStreams.none { isPlayable(it) || it.debridCacheStatus?.state == StreamDebridCacheState.CHECKING }
        ) {
            return streams.filter { it.addonName == XtreamVodRepository.GROUP_NAME && isPlayable(it) }.firstBeforeAvi()
        }

        if (candidateStreams.isEmpty()) return null

        return when (mode) {
            StreamAutoPlayMode.MANUAL,
            StreamAutoPlayMode.RECOMMENDED -> null
            StreamAutoPlayMode.FIRST_STREAM -> candidateStreams.firstOrNull { isPlayable(it) }
            StreamAutoPlayMode.REGEX_MATCH -> {
                val pattern = regexPattern.trim()

                // Try to compile the user regex
                val userRegex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                if (userRegex == null) return null

                // Auto-extract exclusion patterns from negative lookaheads
                val exclusionMatches = Regex("\\(\\?![^)]*?\\(([^)]+)\\)").findAll(pattern)

                val exclusionWords = exclusionMatches
                    .flatMap { match -> match.groupValues[1].split("|") }
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toList()

                val excludeRegex = if (exclusionWords.isNotEmpty()) {
                    runCatching {
                        Regex("\\b(${exclusionWords.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
                    }.getOrNull()
                } else null

                // 1. Build list of ALL regex‑matching streams
                val matchingStreams = candidateStreams.filter { stream ->
                    if (!isPlayable(stream)) return@filter false

                    val searchableText = buildString {
                        append(stream.addonName).append(' ')
                        append(stream.name.orEmpty()).append(' ')
                        append(stream.title.orEmpty()).append(' ')
                        append(stream.description.orEmpty()).append(' ')
                        append(stream.getStreamUrl().orEmpty())
                        if (stream.isTorrent()) append(' ').append(stream.infoHash.orEmpty())
                    }

                    // Must match include pattern
                    if (!userRegex.containsMatchIn(searchableText)) return@filter false

                    // Must NOT match exclusion pattern
                    if (excludeRegex != null && excludeRegex.containsMatchIn(searchableText)) {
                        return@filter false
                    }

                    true
                }

                if (matchingStreams.isEmpty()) return null
                matchingStreams.firstOrNull { isPlayable(it) }
            }

        }
    }
}
