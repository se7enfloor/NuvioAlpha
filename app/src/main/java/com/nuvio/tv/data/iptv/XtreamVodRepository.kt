package com.nuvio.tv.data.iptv

import android.util.Log
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The movie and series lists' state, for the settings. */
data class VodStatus(
    val importing: Boolean = false,
    val movies: Int = 0,
    val series: Int = 0,
    /** When a list was last stored, 0 while none has been. */
    val lastUpdatedMs: Long = 0L,
    val failure: XtreamFailure? = null
)

/**
 * The Xtream logins' movies and series, offered as a source of their own in the stream list,
 * after Nuvio One's On Demand: each login's lists are stored once a day ([IptvVodDatabase]),
 * and the title being opened is looked up by its TMDB id, then by its cleaned name and year.
 */
@Singleton
class XtreamVodRepository @Inject constructor(
    private val accounts: XtreamRepository,
    private val database: IptvVodDatabase,
    private val choices: IptvChannelPreferences,
    private val tmdbService: TmdbService,
    private val tmdbApi: TmdbApi
) {
    private val downloader = XtreamDownloader()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val importMutex = Mutex()
    private val episodesCache = ConcurrentHashMap<String, Pair<String?, List<VodEpisode>>>()
    private val titlesCache = ConcurrentHashMap<String, TitleInfo>()
    private val movieMediaCache = ConcurrentHashMap<String, VodMedia>()

    private val _status = MutableStateFlow(VodStatus())
    val status: StateFlow<VodStatus> = _status.asStateFlow()

    init {
        scope.launch {
            choices.choices.collect {
                position = it.vodPosition
                updateOffered()
            }
        }
        scope.launch {
            // At start-up and whenever logins are added or switched on: lists older than a day
            // are fetched again.
            combine(accounts.accountsLoaded, accounts.accounts) { loaded, list -> loaded to list }
                .filter { (loaded, _) -> loaded }
                .map { (_, list) -> list.filter { it.enabled }.map { it.id } }
                .distinctUntilChanged()
                .collect { sync(force = false) }
        }
    }

    /** Fetches every enabled login's lists again now. */
    fun refreshNow() {
        scope.launch { sync(force = true) }
    }

    private suspend fun sync(force: Boolean) = importMutex.withLock {
        val enabled = accounts.accounts.value.filter { it.enabled }
        if (enabled.isEmpty()) {
            _status.value = VodStatus()
            return@withLock
        }
        _status.value = _status.value.copy(importing = true, failure = null)
        var failure: XtreamFailure? = null
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            for (account in enabled) {
                for (kind in VodKind.entries) {
                    val updated = runCatching { database.updated(account.id, kind) }.getOrNull()
                    if (!force && updated != null && now - updated < REFRESH_MS) continue
                    runCatching {
                        database.replace(account.id, kind) { write -> downloader.streamVodBlocking(account, kind, write) }
                    }.onFailure { e ->
                        val f = (e as? XtreamException)?.failure ?: XtreamFailure.UNREACHABLE
                        if (failure == null) failure = f
                        Log.w(TAG, "${kind.name} list not stored for ${account.name}: $f")
                    }
                }
            }
            episodesCache.clear()
            movieMediaCache.clear()
        }
        val counts = withContext(Dispatchers.IO) {
            runCatching { database.counts(enabled.map { it.id }) }.getOrDefault(0 to 0)
        }
        val lastUpdated = withContext(Dispatchers.IO) {
            enabled.flatMap { account ->
                VodKind.entries.mapNotNull { kind -> runCatching { database.updated(account.id, kind) }.getOrNull() }
            }.maxOrNull() ?: 0L
        }
        _status.value = VodStatus(
            importing = false,
            movies = counts.first,
            series = counts.second,
            lastUpdatedMs = lastUpdated,
            failure = failure
        )
        updateOffered()
    }

    private fun updateOffered() {
        val s = _status.value
        offeredInStreams = choices.choices.value.vodInStreams &&
            accounts.accounts.value.any { it.enabled } &&
            (s.movies + s.series > 0)
    }

    /**
     * The provider copies of a movie or episode, as streams for the stream list: none when the
     * setting is off, nothing is stored yet, or no provider has it.
     */
    suspend fun streamsFor(type: String, videoId: String, season: Int?, episode: Int?): List<Stream> = withContext(Dispatchers.IO) {
        if (!choices.choices.value.vodInStreams) return@withContext emptyList()
        val kind = when (type.lowercase()) {
            "movie" -> VodKind.MOVIE
            "series", "tv" -> VodKind.SERIES
            else -> return@withContext emptyList()
        }
        if (kind == VodKind.SERIES && (season == null || episode == null)) return@withContext emptyList()
        val enabled = accounts.accounts.value.filter { it.enabled }
        if (enabled.isEmpty()) return@withContext emptyList()
        val accountIds = enabled.map { it.id }
        val tmdbId = runCatching { tmdbService.ensureTmdbId(videoId, type) }.getOrNull()
        val candidates = LinkedHashMap<String, VodEntry>()
        if (tmdbId != null) {
            runCatching { database.byTmdb(kind, tmdbId, accountIds) }.getOrDefault(emptyList())
                .forEach { candidates["${it.accountId}:${it.id}"] = it }
        }
        val info = tmdbId?.let { titleInfo(kind, it) }
        if (info != null) {
            for (core in info.cores) {
                runCatching { database.byCore(kind, core, accountIds) }.getOrDefault(emptyList())
                    .filter { e ->
                        // A provider copy that names another TMDB title isn't this one.
                        (e.tmdbId == null || e.tmdbId == tmdbId) &&
                            VodTitles.yearsMatch(e.year, info.year)
                    }
                    .forEach { candidates.putIfAbsent("${it.accountId}:${it.id}", it) }
            }
        }
        if (candidates.isEmpty()) return@withContext emptyList()
        val byId = enabled.associateBy { it.id }
        // Each copy asks its panel for the file's details: side by side, not one after another.
        coroutineScope {
            candidates.values.take(MAX_COPIES).map { entry ->
                async {
                    val account = byId[entry.accountId] ?: return@async emptyList()
                    when (kind) {
                        VodKind.MOVIE -> listOf(movieStream(account, entry))
                        VodKind.SERIES -> episodeStream(account, entry, season!!, episode!!)
                            ?.let { listOf(it) }.orEmpty()
                    }
                }
            }.awaitAll().flatten()
                // Like AIOStreams: best picture first, then the bigger file; unknowns last.
                .sortedWith(
                    compareByDescending<Stream> { it.qualityValue }
                        .thenByDescending { it.behaviorHints?.videoSize ?: -1L }
                )
        }
    }

    /**
     * [source] (the addons' streams) with the provider copies added as a group of their own,
     * placed as set ([VodPosition]). When no addon finds anything, the provider copy is still
     * offered instead of "nothing found".
     */
    fun withProviderCopies(
        source: Flow<NetworkResult<List<AddonStreams>>>,
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?
    ): Flow<NetworkResult<List<AddonStreams>>> {
        if (!choices.choices.value.vodInStreams) return source
        val copies = flow {
            emit(emptyList<Stream>())
            // The logins are read from encrypted storage in the background; right after start-up
            // the first stream list asked for used to see none and left the IPTV group out.
            if (!accounts.accountsLoaded.value) {
                withTimeoutOrNull(ACCOUNTS_WAIT_MS) { accounts.accountsLoaded.first { it } }
            }
            if (accounts.accounts.value.none { it.enabled }) return@flow
            val found = runCatching { streamsFor(type, videoId, season, episode) }.getOrDefault(emptyList())
            if (found.isNotEmpty()) emit(found)
        }
        return combine(source, copies) { result, extra ->
            when {
                extra.isEmpty() -> result
                result is NetworkResult.Success -> NetworkResult.Success(
                    placeGroup(result.data.filterNot { it.addonName == GROUP_NAME }, AddonStreams(GROUP_NAME, null, extra))
                )
                result is NetworkResult.Error -> NetworkResult.Success(listOf(AddonStreams(GROUP_NAME, null, extra)))
                else -> result
            }
        }
    }

    /** The name of the account a movie or episode [url] made here plays from; null for any other link. */
    fun accountLabel(url: String): String? = vodAccountFor(url, accounts.accounts.value)?.displayLabel()

    private suspend fun movieStream(account: XtreamAccount, entry: VodEntry): Stream {
        val key = "${account.id}:${entry.id}"
        val media = movieMediaCache[key]
            ?: runCatching { downloader.movieMedia(account, entry.id) }.getOrNull()?.also { movieMediaCache[key] = it }
        return stream(
            url = "${account.base()}/movie/${enc(account.username)}/${enc(account.password)}/${entry.id}.${entry.ext ?: "mp4"}",
            entry = entry,
            account = account,
            label = entry.name,
            media = media
        )
    }

    private suspend fun episodeStream(
        account: XtreamAccount,
        entry: VodEntry,
        season: Int,
        episode: Int
    ): Stream? {
        val cacheKey = "${account.id}:${entry.id}"
        val (_, episodes) = episodesCache[cacheKey]
            ?: runCatching { downloader.seriesEpisodes(account, entry.id) }.getOrNull()?.also { episodesCache[cacheKey] = it }
            ?: return null
        val match = episodes.firstOrNull { it.season == season && it.episode == episode } ?: return null
        val code = "S%02dE%02d".format(Locale.ROOT, season, episode)
        return stream(
            url = "${account.base()}/series/${enc(account.username)}/${enc(account.password)}/${match.id}.${match.ext}",
            entry = entry,
            account = account,
            label = listOfNotNull(entry.name, match.title.takeIf { it.isNotBlank() && !it.contains(code, ignoreCase = true) })
                .joinToString(" · "),
            media = match.media,
            seasonEpisode = listOf("S%02d".format(Locale.ROOT, season), "E%02d".format(Locale.ROOT, episode))
        )
    }

    /**
     * A provider copy as a source card, written by the user's AIOStreams name and description
     * templates ([IptvStreamTemplates]): the account sits where AIOStreams puts the network.
     * What the provider doesn't send (sound, size, language) leaves its line out.
     */
    private fun stream(
        url: String,
        entry: VodEntry,
        account: XtreamAccount,
        label: String,
        media: VodMedia?,
        seasonEpisode: List<String>? = null
    ): Stream {
        val quality = nameQuality(entry.name) ?: media?.let { mediaQuality(it) }
        val size = media?.estimatedBytes()
        val card = IptvStreamTemplates.render(
            resolution = quality,
            visualTags = listOfNotNull(media?.colorTransfer?.let { hdrLabel(it) }),
            network = "📡 " + account.displayLabel().uppercase(Locale.ROOT),
            title = label,
            seasonEpisode = seasonEpisode,
            audioTags = listOfNotNull(media?.audioCodec?.let { audioCodecLabel(it) }),
            audioChannels = listOfNotNull(media?.channels?.let { channelsLabel(it) }),
            languages = listOfNotNull(media?.audioLanguage),
            sizeBytes = size
        )
        return Stream(
            name = card.name,
            title = label,
            description = card.description,
            url = url,
            ytId = null,
            infoHash = null,
            fileIdx = null,
            externalUrl = null,
            behaviorHints = StreamBehaviorHints(
                notWebReady = null,
                // The same for every provider episode: "next episode from the same source"
                // carries on with the provider's copy.
                bingeGroup = BINGE_GROUP,
                countryWhitelist = null,
                proxyHeaders = null,
                videoSize = size
            ),
            addonName = GROUP_NAME,
            addonLogo = null,
            quality = quality,
            qualityValue = when (quality) {
                "4K" -> 2160
                "1080p" -> 1080
                "720p" -> 720
                "SD" -> 480
                else -> -1
            }
        )
    }

    /** The title's names (English, original, the device's language) and year, from TMDB. */
    private suspend fun titleInfo(kind: VodKind, tmdbId: String): TitleInfo? {
        val key = "${kind.name}:$tmdbId"
        titlesCache[key]?.let { return it }
        val id = tmdbId.toIntOrNull() ?: return null
        val apiKey = tmdbService.apiKey()
        val language = Locale.getDefault().toLanguageTag()
        val languages = listOf("en-US", language).distinct()
        val names = LinkedHashSet<String>()
        var year: Int? = null
        for (lang in languages) {
            val details = runCatching {
                if (kind == VodKind.MOVIE) tmdbApi.getMovieDetails(id, apiKey, lang) else tmdbApi.getTvDetails(id, apiKey, lang)
            }.getOrNull()?.takeIf { it.isSuccessful }?.body() ?: continue
            listOfNotNull(details.title, details.name, details.originalTitle, details.originalName)
                .filter { it.isNotBlank() }
                .forEach { names += it }
            if (year == null) {
                year = (details.releaseDate ?: details.firstAirDate)?.take(4)?.toIntOrNull()
            }
        }
        if (names.isEmpty()) return null
        val cores = names.map { VodTitles.coreKey(it) }.filter { it.length >= 2 }.distinct()
        return TitleInfo(cores, year).also { titlesCache[key] = it }
    }

    private class TitleInfo(val cores: List<String>, val year: Int?)

    private fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")

    /** "4K", "1080p", "720p" or "SD" from the file's picture size (by width: wide films are short). */
    private fun mediaQuality(media: VodMedia): String? {
        val w = media.width ?: return media.height?.let { h ->
            when {
                h >= 2000 -> "4K"
                h >= 1000 -> "1080p"
                h >= 700 -> "720p"
                else -> "SD"
            }
        }
        return when {
            w >= 3800 -> "4K"
            w >= 1900 -> "1080p"
            w >= 1260 -> "720p"
            else -> "SD"
        }
    }

    private fun audioCodecLabel(codec: String): String = when (codec.lowercase()) {
        "ac3" -> "DD"
        "eac3" -> "DD+"
        "truehd" -> "TrueHD"
        "dts" -> "DTS"
        "aac" -> "AAC"
        "mp3" -> "MP3"
        "opus" -> "Opus"
        "flac" -> "FLAC"
        else -> codec.uppercase()
    }

    private fun hdrLabel(transfer: String): String? = when (transfer.lowercase()) {
        "smpte2084" -> "HDR10"
        "arib-std-b67" -> "HLG"
        else -> null
    }

    private fun channelsLabel(channels: Int): String = when (channels) {
        1 -> "1.0"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${channels}ch"
    }

    /** "4K", "1080p", "720p" or "SD" from a provider's title, if it says. */
    private fun nameQuality(name: String): String? {
        val n = name.lowercase()
        return when {
            Regex("""\b(4k|uhd|2160p?)\b""").containsMatchIn(n) -> "4K"
            Regex("""\b(fhd|1080p?)\b""").containsMatchIn(n) -> "1080p"
            Regex("""\b(720p?)\b""").containsMatchIn(n) -> "720p"
            Regex("""\bsd\b""").containsMatchIn(n) -> "SD"
            else -> null
        }
    }

    companion object {
        /** The stream list's group (tab) for provider copies. */
        private const val ACCOUNTS_WAIT_MS = 5_000L
        const val GROUP_NAME = "VOD"
        const val BINGE_GROUP = "nuvio-iptv-vod"

        /**
         * True while provider movies / series are stored and offered in the stream list: Play
         * stays available for a title no addon can stream, since a provider may have it.
         */
        @Volatile
        var offeredInStreams: Boolean = false
            private set

        /** Where the group goes, kept up to date from the profile's settings. */
        @Volatile
        var position: String = VodPosition.FIRST
            private set

        /** Puts the provider group in its set place among [ordered] groups. */
        fun placeGroup(ordered: List<AddonStreams>, mine: AddonStreams): List<AddonStreams> = when (position) {
            VodPosition.AFTER_FIRST -> ordered.take(1) + mine + ordered.drop(1)
            VodPosition.LAST -> ordered + mine
            else -> listOf(mine) + ordered
        }
        private const val TAG = "XtreamVod"
        private const val REFRESH_MS = 24 * 60 * 60 * 1000L
        private const val MAX_COPIES = 8
    }
}

/** The account whose movie or episode link [url] is. */
internal fun vodAccountFor(url: String, accounts: List<XtreamAccount>): XtreamAccount? {
    fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
    return accounts.firstOrNull { account ->
        val login = "${enc(account.username)}/${enc(account.password)}/"
        url.startsWith("${account.base()}/movie/$login") || url.startsWith("${account.base()}/series/$login")
    }
}
