package com.nuvio.tv.data.iptv

// Adapted from Nuvio One's Live TV repository (github.com/zoga2o3-ops/Nuvio-One, GPL-3.0,
// livetv/data/LiveTvRepository.kt: downloadXtream, writeXtreamPlaylist, download, httpError).

import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fetches an Xtream login's live channels into a zipped M3U file: the account is checked, the
 * categories are read in the provider's order, and the channel list is streamed straight to disk
 * (a provider's list can run to megabytes; the Mi Box has a ~170 MB heap). When the API fails the
 * classic get.php playlist is downloaded instead.
 *
 * Its own OkHttp client, so no shared logging interceptor ever sees the password in a URL.
 */
internal class XtreamDownloader {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .apply { ForgivingTls.trustManager?.let { tm -> ForgivingTls.socketFactory?.let { sslSocketFactory(it, tm) } } }
            .build()
    }

    private val measure by lazy { VodMeasure(http) }

    /** The picture size of a movie or episode file, read from its start; null when it can't be told. */
    suspend fun pictureSize(url: String, account: XtreamAccount): PictureSize? =
        measure.pictureSize(url, account.userAgent.ifBlank { DEFAULT_UA })

    /** Checks the login only. Throws [XtreamException]. */
    suspend fun checkAccount(account: XtreamAccount): XtreamAccountInfo = withContext(Dispatchers.IO) {
        val text = try {
            getText(account.apiUrl(), account.userAgent)
        } catch (e: XtreamException) {
            throw e
        } catch (_: IOException) {
            throw XtreamException(XtreamFailure.UNREACHABLE)
        }
        val info = runCatching { JSONObject(text) }.getOrNull()
            ?: throw XtreamException(XtreamFailure.BAD_RESPONSE)
        readAccount(info)
    }

    private fun readAccount(json: JSONObject): XtreamAccountInfo {
        val ui = json.optJSONObject("user_info")
            ?: throw XtreamException(if (json.has("user_info")) XtreamFailure.AUTH_FAILED else XtreamFailure.BAD_RESPONSE)
        if (ui.optString("auth") == "0") throw XtreamException(XtreamFailure.AUTH_FAILED)
        val status = ui.optString("status")
        val expires = ui.optString("exp_date").toLongOrNull()
        if (status.equals("Expired", ignoreCase = true)) throw XtreamException(XtreamFailure.EXPIRED)
        if (expires != null && expires > 0 && expires * 1000 < System.currentTimeMillis()) {
            throw XtreamException(XtreamFailure.EXPIRED)
        }
        if (status.isNotBlank() && !status.equals("Active", ignoreCase = true)) {
            throw XtreamException(XtreamFailure.INACTIVE, status)
        }
        val formats = ui.optJSONArray("allowed_output_formats")?.let { arr ->
            (0 until arr.length()).map { arr.optString(it).lowercase() }.toSet()
        } ?: emptySet()
        return XtreamAccountInfo(
            status = status.ifBlank { null },
            expiresAtEpochSec = expires?.takeIf { it > 0 },
            maxConnections = ui.optString("max_connections").toIntOrNull(),
            allowedOutputFormats = formats
        )
    }

    /**
     * A provider's whole movie or series list (get_vod_streams / get_series), read one title at a
     * time so a list of tens of thousands never sits in memory. After Nuvio One's On Demand
     * import. Returns how many titles were handed to [onItem]. Throws [XtreamException].
     * Blocking: call it off the main thread (it runs inside a database transaction).
     */
    fun streamVodBlocking(account: XtreamAccount, kind: VodKind, onItem: (VodEntry) -> Unit): Int {
        val action = if (kind == VodKind.MOVIE) "get_vod_streams" else "get_series"
        val request = Request.Builder().url("${account.apiUrl()}&action=$action")
            .header("User-Agent", account.userAgent.ifBlank { DEFAULT_UA }).build()
        var count = 0
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw httpFailure(response.code)
            val body = response.body ?: throw XtreamException(XtreamFailure.BAD_RESPONSE)
            JsonReader(body.charStream()).use { reader ->
                reader.isLenient = true
                val keyed = when (reader.peek()) {
                    JsonToken.BEGIN_ARRAY -> false
                    JsonToken.BEGIN_OBJECT -> true
                    else -> return@use
                }
                if (keyed) reader.beginObject() else reader.beginArray()
                while (reader.hasNext()) {
                    if (keyed) reader.nextName()
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    val f = readFlat(reader)
                    val id = (if (kind == VodKind.MOVIE) f["stream_id"] else f["series_id"]) ?: continue
                    val name = f["name"]?.trim().orEmpty().ifBlank { f["title"]?.trim().orEmpty() }
                    if (name.isBlank()) continue
                    val latest = VodTitles.latestYear()
                    onItem(
                        VodEntry(
                            accountId = account.id,
                            kind = kind,
                            id = id,
                            name = name,
                            // Providers often send an empty year: the next field, then the name.
                            year = listOf(f["year"], f["releaseDate"], f["release_date"])
                                .firstNotNullOfOrNull { yearOf(it) }
                                ?.takeIf { it <= latest }
                                ?: VodTitles.releaseYearInName(name),
                            tmdbId = (f["tmdb"] ?: f["tmdb_id"])?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it.all(Char::isDigit) },
                            ext = f["container_extension"]?.trim()?.takeIf { it.isNotEmpty() }
                        )
                    )
                    count++
                }
            }
        }
        return count
    }

    /** A series' episodes (get_series_info), with the TMDB id the provider gives, if any. */
    suspend fun seriesEpisodes(account: XtreamAccount, seriesId: String): Pair<String?, List<VodEpisode>> = withContext(Dispatchers.IO) {
        val text = getText("${account.apiUrl()}&action=get_series_info&series_id=$seriesId", account.userAgent)
        val json = org.json.JSONObject(text)
        val tmdb = json.optJSONObject("info")?.optString("tmdb")?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
        val episodes = ArrayList<VodEpisode>()
        json.optJSONObject("episodes")?.let { bySeason ->
            bySeason.keys().forEach { seasonKey ->
                val list = bySeason.optJSONArray(seasonKey) ?: return@forEach
                for (i in 0 until list.length()) {
                    val e = list.optJSONObject(i) ?: continue
                    val id = e.optString("id").ifBlank { continue }
                    val number = e.optString("episode_num").toIntOrNull() ?: (i + 1)
                    episodes += VodEpisode(
                        season = e.optString("season").toIntOrNull() ?: seasonKey.toIntOrNull() ?: 1,
                        episode = number,
                        id = id,
                        ext = e.optString("container_extension").ifBlank { "mp4" },
                        title = e.optString("title"),
                        media = VodMedia.from(e.optJSONObject("info"))
                    )
                }
            }
        }
        tmdb to episodes
    }

    /** A movie's file details (get_vod_info): picture, sound, length. Null if the panel says nothing. */
    suspend fun movieMedia(account: XtreamAccount, vodId: String): VodMedia? = withContext(Dispatchers.IO) {
        val text = getText("${account.apiUrl()}&action=get_vod_info&vod_id=$vodId", account.userAgent)
        VodMedia.from(org.json.JSONObject(text).optJSONObject("info"))
    }

    /** One JSON object's simple fields as text (nested values skipped). */
    private fun readFlat(reader: JsonReader): Map<String, String> {
        val f = HashMap<String, String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            when (reader.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> f[name] = reader.nextString()
                JsonToken.BOOLEAN -> f[name] = reader.nextBoolean().toString()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return f
    }

    private fun yearOf(value: String?): Int? =
        value?.let { YEAR.find(it)?.value?.toIntOrNull() }

    private fun getText(url: String, userAgent: String): String {
        val request = Request.Builder().url(url).header("User-Agent", userAgent.ifBlank { DEFAULT_UA }).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw httpFailure(response.code)
            return response.body?.string() ?: throw XtreamException(XtreamFailure.BAD_RESPONSE)
        }
    }

    /** The HTTP answers people actually hit, as failures the settings can name. */
    private fun httpFailure(code: Int): XtreamException = when (code) {
        // Not standard codes: Xtream panels use these when an account is over its connection
        // limit, expired, or blocked for the moment. 884: the provider blocked this app.
        401, 403, 456, 458, 461, 884 -> XtreamException(XtreamFailure.REFUSED, "HTTP $code")
        else -> XtreamException(XtreamFailure.UNREACHABLE, "HTTP $code")
    }

    companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
        private val YEAR = Regex("""(19|20)\d{2}""")
    }
}
