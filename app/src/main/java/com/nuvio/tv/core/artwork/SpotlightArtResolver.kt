package com.nuvio.tv.core.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.nuvio.tv.core.tmdb.TmdbApiKey
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbImage
import com.nuvio.tv.domain.model.MetaPreview
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** What a spotlight card draws: the art, and which part of it stays in the card. */
@Immutable
data class SpotlightArt(val url: String, val biasX: Float = 0f, val biasY: Float = 0f)

/**
 * Art for the 4:5 cards of spotlight rows. The middle of a wide backdrop often cuts faces in half,
 * so a title's textless TMDB poster comes first (nearly the card's shape, kept from the top), and
 * the backdrop, cut around its faces or detail, stands in when there is none. Each title is worked
 * out once and remembered on the device.
 */
@Singleton
class SpotlightArtResolver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService
) {
    /** [value]: a poster address, empty when the title has no usable one; or a crop bias. */
    private class Entry(val value: String, val until: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val permits = Semaphore(PARALLEL)
    private val entries = ConcurrentHashMap<String, Entry>()
    private val running = ConcurrentHashMap<String, Deferred<SpotlightArt>>()
    private val prefs by lazy { context.getSharedPreferences("spotlight_art", Context.MODE_PRIVATE) }
    private val stored: Deferred<Unit> = scope.async(Dispatchers.IO) { load() }

    init {
        // Titles given up on without a key get another look once there is one.
        TmdbApiKey.onChange { entries.entries.removeAll { it.key.startsWith(POSTER) && it.value.value.isEmpty() } }
    }

    /** The answer when it is already known, so a card seen before draws the right art at once. */
    fun known(meta: MetaPreview, backdrop: String): SpotlightArt? {
        val poster = valid(posterKey(meta)) ?: return null
        if (poster.isNotEmpty()) return posterArt(poster)
        return valid(CROP + backdrop)?.toFloatOrNull()?.let { SpotlightArt(backdrop, biasX = it) }
    }

    suspend fun resolve(meta: MetaPreview, backdrop: String): SpotlightArt {
        stored.await()
        known(meta, backdrop)?.let { return it }
        val key = posterKey(meta) + "|" + backdrop
        // Outlives the card: a row scrolled past still finishes, and is ready next time.
        val work = running.computeIfAbsent(key) {
            scope.async {
                try {
                    permits.withPermit { work(meta, backdrop) }
                } finally {
                    running.remove(key)
                }
            }
        }
        return work.await()
    }

    private suspend fun work(meta: MetaPreview, backdrop: String): SpotlightArt = try {
        val poster = valid(posterKey(meta)) ?: findPoster(meta)
        if (poster.isNotEmpty()) posterArt(poster) else SpotlightArt(backdrop, biasX = cropOf(backdrop))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "No spotlight art for ${meta.id}: ${e.javaClass.simpleName}")
        SpotlightArt(backdrop)
    }

    /** The first good textless poster, or an empty string. */
    private suspend fun findPoster(meta: MetaPreview): String {
        val key = posterKey(meta)
        val images = runCatching {
            val tmdbId = tmdbService.ensureTmdbId(meta.id, meta.apiType, meta.imdbId)?.toIntOrNull() ?: return@runCatching null
            when (meta.apiType.lowercase()) {
                "series", "tv" -> tmdbApi.getTvImages(tmdbId, TmdbApiKey.current, "null")
                else -> tmdbApi.getMovieImages(tmdbId, TmdbApiKey.current, "null")
            }.body()
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        // No answer (no key, no connection, unknown id) is not "no poster": ask again soon.
        if (images == null) return "".also { remember(key, it, RETRY_MS, store = false) }

        var unread = false
        for (path in textlessPosterPaths(images.posters.orEmpty())) {
            val bitmap = loadBitmap("${TMDB_IMAGE}w154$path", null)
            if (bitmap == null) {
                unread = true
                continue
            }
            if (SpotlightCrop.isUsablePoster(bitmap.pixels(), bitmap.width, bitmap.height)) {
                return "${TMDB_IMAGE}w780$path".also { remember(key, it, KEEP_MS, store = true) }
            }
        }
        return "".also { remember(key, it, if (unread) RETRY_MS else KEEP_MS, store = !unread) }
    }

    private suspend fun cropOf(backdrop: String): Float {
        val key = CROP + backdrop
        valid(key)?.toFloatOrNull()?.let { return it }
        val loaded = loadBitmap(backdrop, SCAN_WIDTH)
        if (loaded == null) {
            remember(key, "0", RETRY_MS, store = false)
            return 0f
        }
        // The face detector takes only RGB_565 art of an even width.
        val height = (loaded.height * SCAN_WIDTH.toFloat() / loaded.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(loaded, SCAN_WIDTH, height, true)
        val bias = SpotlightCrop.biasFor(scaled.pixels(), SCAN_WIDTH, height, facesIn(scaled))
        remember(key, bias.toString(), KEEP_MS, store = true)
        return bias
    }

    private fun facesIn(art: Bitmap): List<ArtFace> = runCatching {
        val bitmap = if (art.config == Bitmap.Config.RGB_565) art else art.copy(Bitmap.Config.RGB_565, false)
        val found = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
        val count = FaceDetector(bitmap.width, bitmap.height, MAX_FACES).findFaces(bitmap, found)
        val middle = PointF()
        found.take(count).filterNotNull()
            .filter { it.confidence() >= MIN_CONFIDENCE && it.eyesDistance() >= bitmap.width * MIN_EYES }
            .map { face ->
                face.getMidPoint(middle)
                ArtFace(middle.x, face.eyesDistance())
            }
    }.getOrDefault(emptyList())

    private suspend fun loadBitmap(url: String, width: Int?): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .apply { if (width != null) size(width, width * 9 / 16) }
            // Read once: it must not push the cards' own art out of memory.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .allowHardware(false)
            .build()
        return ((context.imageLoader.execute(request) as? SuccessResult)?.image)?.toBitmap()
    }

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun posterArt(url: String) = SpotlightArt(url, biasY = -1f)

    private fun posterKey(meta: MetaPreview) = "$POSTER${meta.apiType}:${ArtworkChoices.key(meta.id) ?: meta.id}"

    private fun valid(key: String): String? = entries[key]?.takeIf { it.until > System.currentTimeMillis() }?.value

    private fun remember(key: String, value: String, keepMs: Long, store: Boolean) {
        val entry = Entry(value, System.currentTimeMillis() + keepMs)
        entries[key] = entry
        if (store) prefs.edit().putString(key, "${entry.until} $value").apply()
    }

    private fun load() {
        val now = System.currentTimeMillis()
        val read = prefs.all.mapNotNull { (key, text) ->
            val until = (text as? String)?.substringBefore(' ')?.toLongOrNull() ?: return@mapNotNull null
            key to Entry(text.substringAfter(' '), until)
        }
        val kept = read.filter { it.second.until > now }.sortedByDescending { it.second.until }.take(MAX_STORED)
        kept.forEach { (key, entry) -> entries.putIfAbsent(key, entry) }
        if (kept.size < prefs.all.size) {
            val keep = kept.mapTo(HashSet()) { it.first }
            prefs.edit().apply { read.forEach { if (it.first !in keep) remove(it.first) } }.apply()
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun spotlightArtResolver(): SpotlightArtResolver
    }

    companion object {
        private const val TAG = "SpotlightArt"
        private const val POSTER = "p:"
        private const val CROP = "c:"
        private const val TMDB_IMAGE = "https://image.tmdb.org/t/p/"
        private const val PARALLEL = 3
        private const val MAX_TRIED = 4
        private const val MIN_WIDTH = 500
        private const val SCAN_WIDTH = 780
        private const val MAX_FACES = 8
        private const val MIN_CONFIDENCE = 0.5f
        /** Smaller "faces" are mostly noise in the art. */
        private const val MIN_EYES = 0.012f
        private const val MAX_STORED = 1500
        private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000
        private const val RETRY_MS = 5L * 60 * 1000

        /** The best-rated posters without a language, which TMDB uses for "no text". */
        internal fun textlessPosterPaths(posters: List<TmdbImage>): List<String> = posters
            .filter { it.iso6391.isNullOrBlank() && !it.filePath.isNullOrBlank() && (it.width ?: 0) >= MIN_WIDTH }
            .sortedWith(compareByDescending<TmdbImage> { it.voteAverage ?: 0.0 }.thenByDescending { it.voteCount ?: 0 })
            .take(MAX_TRIED)
            .mapNotNull { it.filePath }
    }
}

/** How long a card stays plain before it shows the backdrop's middle until the answer comes. */
private const val SPOTLIGHT_WAIT_MS = 4_000L

/** Null while the art is being worked out; the card then shows its plain ground, not art that jumps. */
@Composable
internal fun rememberSpotlightArt(meta: MetaPreview, backdrop: String): SpotlightArt? {
    val context = LocalContext.current
    val resolver = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, SpotlightArtResolver.Access::class.java)
            .spotlightArtResolver()
    }
    var art by remember(resolver, meta.id, backdrop) { mutableStateOf(resolver.known(meta, backdrop)) }
    LaunchedEffect(resolver, meta.id, backdrop) {
        if (art != null) return@LaunchedEffect
        art = withTimeoutOrNull(SPOTLIGHT_WAIT_MS) { resolver.resolve(meta, backdrop) }
        if (art == null) {
            art = SpotlightArt(backdrop)
            art = resolver.resolve(meta, backdrop)
        }
    }
    return art
}
