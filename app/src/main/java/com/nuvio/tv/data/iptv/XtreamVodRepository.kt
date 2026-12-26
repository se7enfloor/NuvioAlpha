package com.nuvio.tv.data.iptv

import android.content.Context
import android.util.Log
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.RecommendedSource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
    val failure: XtreamFailure? = null,
    /** Each switched on login's own numbers, by account id. */
    val byAccount: Map<String, VodAccountStatus> = emptyMap(),
    /** The logins whose lists are being fetched, or wait for it. */
    val updating: Set<String> = emptySet()
)

/** What the providers have of a title; [settled] once they have all been asked. */
private class ProviderCopies(val streams: List<Stream>, val settled: Boolean)

data class VodAccountStatus(
    val movies: Int = 0,
    val series: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val failure: XtreamFailure? = null
)

/**
 * The Xtream logins' movies and series, offered as a source of their own in the stream list,
 * after Nuvio One's On Demand: each login's lists are stored as often as the channel lists
 * (the "check playlists for updates every" setting; [IptvVodDatabase]),
 * and the title being opened is looked up by its TMDB id, then by its cleaned name and year.
 */
@Singleton
class XtreamVodRepository @Inject constructor(
    private val accounts: XtreamRepository,
    private val database: IptvVodDatabase,
    private val choices: IptvChannelPreferences,
    private val liveTvPreferences: com.nuvio.tv.livetv.data.LiveTvPreferences,
    private val tmdbService: TmdbService,
    private val tmdbApi: TmdbApi,
    @ApplicationContext private val context: Context
) {
    private val downloader = XtreamDownloader()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val importMutex = Mutex()
    private val episodesCache = ConcurrentHashMap<String, Pair<String?, List<VodEpisode>>>()
    private val titlesCache = ConcurrentHashMap<String, TitleInfo>()
    private val movieMediaCache = ConcurrentHashMap<String, VodMedia>()
    /** Heights read from the files themselves ([measured]); a file never changes under its id. */
    private val measuredHeights by lazy { context.getSharedPreferences("iptv_vod_measured", Context.MODE_PRIVATE) }
    /** Files that did not say, and when they were asked: not again for a while. */
    private val unmeasurable = ConcurrentHashMap<String, Long>()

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
            // At start-up and whenever logins are added or switched on: lists past their update time
            // are fetched again.
            combine(accounts.accountsLoaded, accounts.accounts) { loaded, list -> loaded to list }
                .filter { (loaded, _) -> loaded }
                .map { (_, list) -> list.filter { it.enabled }.map { it.id } }
                .distinctUntilChanged()
                .collect { sync(force = false) }
        }
        scope.launch {
            // TV boxes keep the app running for days, so the lists' age is looked at now and then too.
            while (true) {
                delay(DUE_CHECK_MS)
                awaitNothingPlaying()
                runCatching { if (anyListDue()) sync(force = false) }
                    .onFailure { if (it is CancellationException) throw it else Log.w(TAG, "Update check failed", it) }
            }
        }
    }

    /** Neither Nuvio's player nor Live TV in full screen: an update by itself stays out of their way. */
    private suspend fun awaitNothingPlaying() {
        combine(BackgroundWork.nuvioPlaying, BackgroundWork.liveHold, LiveTvFullscreen.active) { player, hold, live ->
            !player && !hold && !live
        }.first { it }
    }

    /** How old a list may get: as long as the channel lists. */
    private suspend fun refreshAfterMs(): Long = vodRefreshMs(liveTvPreferences.currentSettings().playlistRefreshHours)

    private suspend fun anyListDue(): Boolean = withContext(Dispatchers.IO) {
        val refreshAfter = refreshAfterMs()
        val now = System.currentTimeMillis()
        accounts.accounts.value.filter { it.enabled }.any { account ->
            VodKind.entries.any { kind ->
                vodListDue(runCatching { database.updated(account.id, kind) }.getOrNull(), now, refreshAfter)
            }
        }
    }

    /** Fetches every enabled login's lists again now, or only [accountId]'s. */
    fun refreshNow(accountId: String? = null) {
        val ids = accounts.accounts.value.filter { it.enabled && (accountId == null || it.id == accountId) }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        _status.update { it.copy(updating = it.updating + ids) }
        scope.launch { sync(force = true, only = ids) }
    }

    /** With [force], [only] is what gets fetched again; the others just follow their update time. */
    private suspend fun sync(force: Boolean, only: Set<String> = emptySet()) = importMutex.withLock {
        val enabled = accounts.accounts.value.filter { it.enabled }
        if (enabled.isEmpty()) {
            _status.value = VodStatus()
            return@withLock
        }
        _status.update { it.copy(importing = true, failure = null) }
        val failures = _status.value.byAccount.mapNotNull { (id, s) -> s.failure?.let { id to it } }.toMap().toMutableMap()
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val refreshAfter = refreshAfterMs()
            for (account in enabled) {
                for (kind in VodKind.entries) {
                    val updated = runCatching { database.updated(account.id, kind) }.getOrNull()
                    val forced = force && account.id in only
                    if (!forced && !vodListDue(updated, now, refreshAfter)) continue
                    _status.update { it.copy(updating = it.updating + account.id) }
                    if (kind == VodKind.entries.first()) failures -= account.id
                    runCatching {
                        database.replace(account.id, kind) { write -> downloader.streamVodBlocking(account, kind, write) }
                    }.onFailure { e ->
                        val f = (e as? XtreamException)?.failure ?: XtreamFailure.UNREACHABLE
                        failures[account.id] = f
                        Log.w(TAG, "${kind.name} list not stored for ${account.name}: $f")
                    }
                }
                _status.update { it.copy(updating = it.updating - account.id) }
            }
            episodesCache.clear()
            movieMediaCache.clear()
        }
        val counts = withContext(Dispatchers.IO) {
            runCatching { database.counts(enabled.map { it.id }) }.getOrDefault(0 to 0)
        }
        val byAccount = withContext(Dispatchers.IO) {
            enabled.associate { account ->
                val own = runCatching { database.counts(listOf(account.id)) }.getOrDefault(0 to 0)
                val updated = VodKind.entries.mapNotNull { kind -> runCatching { database.updated(account.id, kind) }.getOrNull() }.maxOrNull() ?: 0L
                account.id to VodAccountStatus(own.first, own.second, updated, failures[account.id])
            }
        }
        _status.update {
            VodStatus(
                importing = false,
                movies = counts.first,
                series = counts.second,
                lastUpdatedMs = byAccount.values.maxOfOrNull { own -> own.lastUpdatedMs } ?: 0L,
                failure = byAccount.values.firstNotNullOfOrNull { own -> own.failure },
                byAccount = byAccount,
                updating = it.updating - only
            )
        }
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
            // A season listed as a series of its own only answers for that season.
            val named = season?.let { info.seasons[it] }
            val wanted = info.cores.map { it to info.year } + named?.cores.orEmpty().map { it to named?.year }
            val wantedCores = wanted.mapTo(HashSet()) { it.first }
            for ((core, wantedYear) in wanted) {
                runCatching { database.byCore(kind, core, accountIds) }.getOrDefault(emptyList())
                    .filter { e ->
                        // A provider copy that names another TMDB title isn't this one.
                        (e.tmdbId == null || e.tmdbId == tmdbId) &&
                            VodTitles.yearsMatch(e.year, wantedYear) &&
                            (e.tmdbId != null || VodTitles.isNamedAs(e.name, e.year, wantedCores))
                    }
                    .forEach { candidates.putIfAbsent("${it.accountId}:${it.id}", it) }
            }
        }
        if (candidates.isEmpty()) return@withContext emptyList()
        val byId = enabled.associateBy { it.id }
        // Each copy asks its panel for the file's details: side by side, not one after another.
        coroutineScope {
            // The ones named as the best picture first, so that the limit does not leave them out.
            candidates.values.sortedByDescending { heightOf(nameQuality(it.name)) ?: 0 }.take(MAX_COPIES).map { entry ->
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
        // What the addons have found so far, for whether measuring a copy could change the pick.
        val addonsFound = MutableStateFlow(AddonsFound(emptyList(), done = false))
        val watchedSource = source
            .onEach { result ->
                if (result is NetworkResult.Success) {
                    addonsFound.update { it.copy(streams = result.data.flatMap { group -> group.streams }) }
                }
            }
            .onCompletion { addonsFound.update { it.copy(done = true) } }
        val copies = flow {
            emit(ProviderCopies(emptyList(), settled = false))
            // The logins are read from encrypted storage in the background; right after start-up
            // the first stream list asked for used to see none and left the IPTV group out.
            if (!accounts.accountsLoaded.value) {
                withTimeoutOrNull(ACCOUNTS_WAIT_MS) { accounts.accountsLoaded.first { it } }
            }
            val found = if (accounts.accounts.value.none { it.enabled }) emptyList()
            else try {
                streamsFor(type, videoId, season, episode)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val known = found.map { it.withMeasuredHeight() }
            emit(ProviderCopies(known, settled = true))
            if (measureCopies(known, addonsFound)) {
                emit(ProviderCopies(known.map { it.withMeasuredHeight() }, settled = true))
            }
        }
        return combine(watchedSource, copies) { result, provider ->
            val extra = provider.streams
            val nothingFound = result is NetworkResult.Error || (result is NetworkResult.Success && result.data.all { it.streams.isEmpty() })
            when {
                // Not "no sources" while the provider is still being asked: auto-play would give up.
                nothingFound && !provider.settled -> NetworkResult.Loading
                extra.isEmpty() -> result
                result is NetworkResult.Success -> NetworkResult.Success(
                    placeGroup(result.data.filterNot { it.addonName == GROUP_NAME }, AddonStreams(GROUP_NAME, null, extra))
                )
                result is NetworkResult.Error -> NetworkResult.Success(listOf(AddonStreams(GROUP_NAME, null, extra)))
                else -> result
            }
        }
    }

    private data class AddonsFound(val streams: List<Stream>, val done: Boolean)

    private fun measureKey(url: String): String? = vodAccountFor(url, accounts.accounts.value)?.let {
        "${it.id}:${if ("/series/" in url) "series" else "movie"}:${url.substringAfterLast('/')}"
    }

    private fun Stream.withMeasuredHeight(): Stream {
        if (verifiedHeight != null) return this
        val key = url?.let { measureKey(it) } ?: return this
        return measuredHeights.getInt(key, 0).takeIf { it > 0 }?.let { copy(verifiedHeight = it) } ?: this
    }

    /**
     * Reads the resolution from the start of the files whose provider does not tell it, one after
     * another and only where it could change the recommendation: the copy is named as (or, unnamed,
     * may be) a better picture than the addons' best, on a screen that shows it. All within
     * [MEASURE_MS], as auto-play waits for it. True when there is something new.
     */
    private suspend fun measureCopies(copies: List<Stream>, addonsFound: StateFlow<AddonsFound>): Boolean {
        val now = System.currentTimeMillis()
        val waiting = copies.filter { stream ->
            stream.verifiedHeight == null && stream.url?.let { url ->
                measureKey(url)?.let { now - (unmeasurable[it] ?: 0L) > RETRY_MEASURE_MS }
            } == true
        }.sortedByDescending { it.qualityValue }.take(MAX_MEASURED)
        if (waiting.isEmpty()) return false
        val best = addonsFound.map { found ->
            found.done to (RecommendedSource.pick(found.streams, isEpisode = false) { !it.isExternal() && it.getStreamUrl() != null }
                ?.let { RecommendedSource.resolutionOf(it) } ?: 0)
        }.first { (done, height) -> done || height > 0 }.second
        // Without a rival the copy is offered as it is.
        if (best <= 0) return false
        var changed = false
        withTimeoutOrNull(MEASURE_MS) {
            for (stream in waiting) {
                val url = stream.url ?: continue
                val mayBe = minOf(stream.qualityValue.takeIf { it > 0 } ?: 2160, RecommendedSource.limits.maxHeight)
                if (mayBe <= best) continue
                val account = vodAccountFor(url, accounts.accounts.value) ?: continue
                val key = measureKey(url) ?: continue
                // Never against our own player: many logins allow a single connection.
                if (playingUrl.value?.let { vodAccountFor(it, listOf(account)) } != null) continue
                val started = System.currentTimeMillis()
                val playingBefore = playingUrl.value
                unmeasurable[key] = started
                val size = untilPlaybackStarts { downloader.pictureSize(url, account) }
                val height = size?.let { heightOf(mediaQuality(VodMedia(width = it.width, height = it.height))) }
                Log.i(TAG, "Measured ${stream.quality ?: "unnamed"} copy: ${size?.width}x${size?.height} in ${System.currentTimeMillis() - started} ms")
                if (height != null) {
                    unmeasurable.remove(key)
                    measuredHeights.edit().apply {
                        if (measuredHeights.all.size >= MAX_MEASURED_KEPT) clear()
                        putInt(key, height)
                    }.apply()
                    changed = true
                } else if (playingUrl.value != playingBefore) {
                    // Given up for the player, so it still counts as not asked.
                    unmeasurable.remove(key)
                    return@withTimeoutOrNull
                }
            }
        }
        return changed
    }

    /** [block]'s answer, or null as soon as something starts to play. */
    private suspend fun <T : Any> untilPlaybackStarts(block: suspend () -> T?): T? = coroutineScope {
        val before = playingUrl.value
        val work = async { block() }
        val watch = launch {
            playingUrl.first { it != null && it != before }
            work.cancel()
        }
        try {
            work.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Ours when only the work was cancelled; the caller's goes on.
            currentCoroutineContext().ensureActive()
            null
        } finally {
            watch.cancel()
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
            qualityValue = heightOf(quality) ?: -1,
            verifiedHeight = heightOf(media?.takeIf { it.width != null || it.height != null }?.let { mediaQuality(it) })
        )
    }

    private fun heightOf(quality: String?): Int? = when (quality) {
        "4K" -> 2160
        "1080p" -> 1080
        "720p" -> 720
        "SD" -> 480
        else -> null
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
        val countries = mutableSetOf("US", "GB", Locale.getDefault().country.uppercase(Locale.ROOT))
        val seasonNames = HashMap<Int, MutableSet<String>>()
        val seasonYears = HashMap<Int, Int?>()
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
            countries += details.originCountry.orEmpty()
            for (s in details.seasons.orEmpty()) {
                val number = s.seasonNumber?.takeIf { it > 0 } ?: continue
                seasonNames.getOrPut(number) { LinkedHashSet() } += listOfNotNull(details.name, details.originalName)
                    .mapNotNull { VodTitles.namedSeason(it, s.name) }
                seasonYears[number] = s.airDate?.take(4)?.toIntOrNull()
            }
        }
        if (names.isEmpty()) return null
        // "Organize İşler: Karun Hazinesi" is only an alternative title of the series "Organize İşler".
        val others = runCatching {
            if (kind == VodKind.MOVIE) tmdbApi.getMovieAlternativeTitles(id, apiKey) else tmdbApi.getTvAlternativeTitles(id, apiKey)
        }.getOrNull()?.takeIf { it.isSuccessful }?.body()
        (others?.movieTitles ?: others?.tvTitles).orEmpty()
            .filter { it.countryCode in countries }
            .mapNotNullTo(names) { t -> t.title?.takeIf { it.isNotBlank() } }
        return TitleInfo(
            cores = coresOf(names),
            year = year,
            seasons = seasonNames.mapValues { (number, titles) -> SeasonTitles(coresOf(titles), seasonYears[number]) }
        ).also { if (others != null) titlesCache[key] = it }
    }

    private fun coresOf(names: Collection<String>): List<String> =
        names.map { VodTitles.coreKey(it) }.filter { it.length >= 2 }.distinct()

    private class SeasonTitles(val cores: List<String>, val year: Int?)

    private class TitleInfo(val cores: List<String>, val year: Int?, val seasons: Map<Int, SeasonTitles>)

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

        private const val MEASURE_MS = 3_000L
        private const val RETRY_MEASURE_MS = 10 * 60_000L
        private const val MAX_MEASURED = 2
        private const val MAX_MEASURED_KEPT = 1_000

        /** What the player has open, so that a file is not measured alongside it. */
        private val playingUrl = MutableStateFlow<String?>(null)

        fun playerOpened(url: String) {
            playingUrl.value = url.takeIf { it.isNotBlank() }
        }

        /** [url] is no longer playing; another player may already have opened its own. */
        fun playerClosed(url: String) {
            playingUrl.compareAndSet(url, null)
        }

        /**
         * True while provider movies / series are stored and offered in the stream list: Play
         * stays available for a title no addon can stream, since a provider may have it.
         */
        @Volatile
        var offeredInStreams: Boolean = false
            private set

        /** Where the group goes, kept up to date from the profile's settings. */
        @Volatile
        var position: String = VodPosition.BY_RESOLUTION
            private set

        /** Puts the provider group in its set place among [ordered] groups. */
        fun placeGroup(ordered: List<AddonStreams>, mine: AddonStreams): List<AddonStreams> = when (position) {
            VodPosition.AFTER_FIRST -> ordered.take(1) + mine + ordered.drop(1)
            VodPosition.FIRST -> listOf(mine) + ordered
            // By resolution: last as a group, its sources are spread over the list of all of them.
            else -> ordered + mine
        }

        /**
         * [streams] with the provider copies moved up by resolution: each below the addons' sources of its
         * own resolution and above the first lower one. The addons' own order stays; a copy of unknown
         * resolution stays last. Unchanged when another place is set, or with [keepLead] when the
         * copies already lead the list (the show being watched plays from them).
         */
        fun placeByResolution(streams: List<Stream>, keepLead: Boolean = true): List<Stream> {
            if (position != VodPosition.BY_RESOLUTION || keepLead && streams.firstOrNull()?.addonName == GROUP_NAME) return streams
            val (copies, others) = streams.partition { it.addonName == GROUP_NAME }
            if (copies.isEmpty()) return streams
            val result = ArrayList<Stream>(streams.size)
            val waiting = ArrayDeque(copies.sortedByDescending { RecommendedSource.resolutionOf(it) })
            for (other in others) {
                if (waiting.isNotEmpty()) {
                    val height = RecommendedSource.resolutionOf(other)
                    while (height > 0 && waiting.isNotEmpty() && RecommendedSource.resolutionOf(waiting.first()) > height) {
                        result += waiting.removeFirst()
                    }
                }
                result += other
            }
            return result + waiting
        }
        private const val TAG = "XtreamVod"
        private const val DUE_CHECK_MS = 30 * 60 * 1000L
        private const val MAX_COPIES = 8
    }
}

internal fun vodRefreshMs(hours: Int): Long = hours.coerceAtLeast(1) * 60L * 60L * 1000L

/** A list never stored ([updated] null) is always due. */
internal fun vodListDue(updated: Long?, now: Long, refreshAfterMs: Long): Boolean =
    updated == null || now - updated >= refreshAfterMs

/** The account whose movie or episode link [url] is. */
internal fun vodAccountFor(url: String, accounts: List<XtreamAccount>): XtreamAccount? {
    fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
    return accounts.firstOrNull { account ->
        val login = "${enc(account.username)}/${enc(account.password)}/"
        url.startsWith("${account.base()}/movie/$login") || url.startsWith("${account.base()}/series/$login")
    }
}
