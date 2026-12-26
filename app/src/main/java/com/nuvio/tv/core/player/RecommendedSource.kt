package com.nuvio.tv.core.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.view.Display
import com.nuvio.tv.domain.model.Stream
import java.util.Locale

/**
 * Picks the source shown on the "Recommended" card and played by the matching auto-play mode.
 *
 * Left out: cinema recordings, sources the debrid service still has to download, and video this
 * device has no decoder for. The rest, in order: sources that did not just fail to open
 * ([FailedSources]), files the screen can show and the connection can
 * carry, files that hold what their label says (see [Facts.isDoubtful]), the higher resolution, HDR
 * on an HDR screen, what it was made from ([Origin]), embedded subtitles in the app language, and
 * finally the order of the list. The release the previous episode was watched from comes before
 * all of these, unless there is a higher resolution to be had.
 */
object RecommendedSource {
    private const val GB = 1024L * 1024L * 1024L

    /** How much of the measured connection a film may need on average: scenes peak far above it. */
    private const val CONNECTION_SHARE = 0.7

    private const val SHORT_WAIT_MS = 2_000L

    /** What a file was made from, best first; [min4k] and [min1080p] are the least Mbps to expect of it. */
    private enum class Origin(val min4k: Double, val min1080p: Double) {
        REMUX(25.0, 13.6),
        BLURAY(13.6, 6.8),
        WEB_DL(4.6, 1.7),
        WEBRIP(4.6, 1.7),
        OTHER(4.6, 1.7)
    }

    /** What this box and its screen can play. The defaults leave everything in. */
    data class DeviceLimits(
        val maxHeight: Int = 2160,
        val hevc: Boolean = true,
        val hevc4k: Boolean = true,
        val av1: Boolean = true,
        val dolbyVision: Boolean = true,
        val hdrScreen: Boolean = false,
        val dolbyVisionScreen: Boolean = true
    )

    /** Why a source was picked, for the card. */
    data class Reason(
        val resolution: String?,
        val dynamicRange: String?,
        val appLanguageSubtitles: Boolean,
        val sameRelease: Boolean
    )

    @Volatile
    var limits: DeviceLimits = DeviceLimits()

    /** Reads the decoders and the screen once; call off the main thread. */
    fun readDevice(context: Context) {
        limits = runCatching {
            val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
            fun decoderFor(mime: String) = decoders.filter { info ->
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                    // Software decoders open the file but cannot keep up with it.
                    !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                    !info.name.startsWith("c2.android.", ignoreCase = true)
            }
            val hevc = decoderFor("video/hevc")
            val hevc4k = hevc.any { info ->
                runCatching {
                    info.getCapabilitiesForType("video/hevc").videoCapabilities.isSizeSupported(3840, 2160)
                }.getOrDefault(true)
            }
            val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
            @Suppress("DEPRECATION")
            val hdrTypes = display?.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
            DeviceLimits(
                maxHeight = screenHeight(
                    reported = display?.supportedModes?.maxOfOrNull { minOf(it.physicalWidth, it.physicalHeight) },
                    hdr = hdrTypes.isNotEmpty(),
                    decodes4k = hevc4k
                ),
                hevc = hevc.isNotEmpty(),
                hevc4k = hevc4k,
                av1 = decoderFor("video/av01").isNotEmpty(),
                dolbyVision = decoderFor("video/dolby-vision").isNotEmpty(),
                hdrScreen = hdrTypes.isNotEmpty(),
                dolbyVisionScreen = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes
            )
        }.getOrDefault(DeviceLimits())
    }

    /**
     * Some TV boxes draw their menus in 1080p and report only that, while video goes out in 4K.
     * An HDR screen on a box that decodes 4K is taken for a 4K one.
     */
    internal fun screenHeight(reported: Int?, hdr: Boolean, decodes4k: Boolean): Int = when {
        reported == null -> 2160
        hdr && decodes4k -> maxOf(reported, 2160)
        else -> reported.coerceAtLeast(720)
    }

    /**
     * How long the add-ons still searching are worth waiting for once [picked] is the best so far:
     * not at all for a remux that has all this screen can show, a moment for another such source,
     * and null, the usual wait, for anything less. The release the last episode was watched from
     * is waited for too.
     */
    fun waitForBetterMs(
        picked: Stream,
        found: List<Stream>,
        previousBingeGroup: String? = null,
        runtimeMinutes: Int? = null,
        device: DeviceLimits = limits,
        connectionBps: Long? = ConnectionSpeed.bitsPerSecond,
        hasFailed: (Stream) -> Boolean = FailedSources::contains
    ): Long? {
        val facts = factsOf(picked, Locale.ROOT)
        val showsAll = facts.height >= minOf(device.maxHeight, 2160) &&
            (!device.hdrScreen || facts.showsHdrOn(device)) &&
            facts.suits(device, runtimeMinutes, connectionBps) &&
            !facts.isDoubtful(runtimeMinutes) && !hasFailed(picked)
        if (!showsAll) return null
        if (!previousBingeGroup.isNullOrBlank() &&
            StreamAutoPlaySelector.selectBingeGroupMatch(found, previousBingeGroup) == null
        ) return null
        return if (facts.origin == Origin.REMUX) 0L else SHORT_WAIT_MS
    }

    /** Whether [stream] could lose to a higher resolution this screen can still show. */
    fun canBeBeaten(stream: Stream, device: DeviceLimits = limits): Boolean =
        factsOf(stream, Locale.ROOT).height in 1 until minOf(device.maxHeight, 2160)

    /**
     * [release], the one watched so far, unless it just failed to open or [best] has a higher
     * resolution that suits this device.
     */
    internal fun releaseOrBetter(
        release: Stream,
        best: Stream?,
        runtimeMinutes: Int?,
        device: DeviceLimits = limits,
        connectionBps: Long? = ConnectionSpeed.bitsPerSecond,
        hasFailed: (Stream) -> Boolean = FailedSources::contains
    ): Stream {
        if (best != null && hasFailed(release)) return best
        val better = factsOf(best ?: return release, Locale.ROOT)
        val current = factsOf(release, Locale.ROOT).height
        val wins = current > 0 && better.height > current && better.suits(device, runtimeMinutes, connectionBps)
        return if (wins) best else release
    }

    /**
     * IPTV fork: whether the provider's [copy] goes ahead of [best], the other sources' pick: only with a
     * measured resolution above it that suits this device, or when [best] just failed to open.
     */
    internal fun iptvWins(
        copy: Stream,
        best: Stream,
        runtimeMinutes: Int?,
        device: DeviceLimits = limits,
        connectionBps: Long? = ConnectionSpeed.bitsPerSecond,
        hasFailed: (Stream) -> Boolean = FailedSources::contains
    ): Boolean {
        val height = copy.verifiedHeight ?: return false
        if (hasFailed(copy)) return false
        if (hasFailed(best)) return true
        val facts = factsOf(copy, Locale.ROOT)
        val other = factsOf(best, Locale.ROOT).height
        return other > 0 && height > other &&
            facts.suits(device, runtimeMinutes, connectionBps) && !facts.isDoubtful(runtimeMinutes)
    }

    fun pick(
        streams: List<Stream>,
        isEpisode: Boolean,
        previousBingeGroup: String? = null,
        device: DeviceLimits = limits,
        locale: Locale = Locale.getDefault(),
        runtimeMinutes: Int? = null,
        connectionBps: Long? = ConnectionSpeed.bitsPerSecond,
        hasFailed: (Stream) -> Boolean = FailedSources::contains,
        isPlayable: (Stream) -> Boolean
    ): Stream? {
        val eligible = streams.filter { isPlayable(it) }
            .map { it to factsOf(it, locale) }
            .filter { (_, facts) -> facts.isWatchable(device) }
        if (eligible.isEmpty()) return null
        val failed = eligible.map { it.first }.filter(hasFailed).toSet()
        // Stable: equal sources keep the order of the list, which is the addon order.
        val best = eligible.sortedWith(
            compareBy<Pair<Stream, Facts>> { (stream, _) -> if (stream in failed) 1 else 0 }
                .thenBy { (_, facts) -> if (facts.suits(device, runtimeMinutes, connectionBps)) 0 else 1 }
                .thenBy { (_, facts) -> if (facts.isDoubtful(runtimeMinutes)) 1 else 0 }
                .thenByDescending { (_, facts) -> facts.height }
                .thenBy { (_, facts) -> if (device.hdrScreen && facts.showsHdrOn(device)) 0 else 1 }
                .thenBy { (_, facts) -> facts.origin }
                .thenBy { (_, facts) -> if (facts.appLanguageSubtitles) 0 else 1 }
        ).first().first
        if (isEpisode && !previousBingeGroup.isNullOrBlank()) {
            StreamAutoPlaySelector.selectBingeGroupMatch(eligible.map { it.first } - failed, previousBingeGroup)
                ?.let { return releaseOrBetter(it, best, runtimeMinutes, device, connectionBps) }
        }
        return best
    }

    fun reasonFor(
        stream: Stream,
        previousBingeGroup: String? = null,
        locale: Locale = Locale.getDefault(),
        device: DeviceLimits = limits
    ): Reason {
        val facts = factsOf(stream, locale)
        return Reason(
            resolution = when {
                facts.height >= 2160 -> "4K"
                facts.height > 0 -> "${facts.height}p"
                else -> null
            },
            // What this screen shows of it, not everything the file holds.
            dynamicRange = when {
                facts.dolbyVision && device.dolbyVisionScreen -> "Dolby Vision"
                facts.hdr && device.hdrScreen -> "HDR"
                else -> null
            },
            appLanguageSubtitles = facts.appLanguageSubtitles,
            sameRelease = !previousBingeGroup.isNullOrBlank() &&
                StreamAutoPlaySelector.selectBingeGroupMatch(listOf(stream), previousBingeGroup) != null
        )
    }

    private class Facts(
        val height: Int,
        val bytes: Long?,
        val hdr: Boolean,
        val dolbyVision: Boolean,
        val hevc: Boolean,
        val av1: Boolean,
        val cinemaRecording: Boolean,
        val needsDownload: Boolean,
        val origin: Origin,
        val poorlyMade: Boolean,
        subtitles: () -> Boolean
    ) {
        /** Read last, and only for sources that tie: it is the slowest check. */
        val appLanguageSubtitles: Boolean by lazy(LazyThreadSafetyMode.NONE, subtitles)

        fun isWatchable(device: DeviceLimits): Boolean = when {
            cinemaRecording || needsDownload -> false
            av1 && !device.av1 -> false
            hevc && !device.hevc -> false
            height >= 2160 && !av1 && !device.hevc4k -> false
            // Without an HDR layer underneath, Dolby Vision shows in the wrong colours.
            dolbyVision && !hdr && !device.dolbyVision -> false
            else -> true
        }

        /** Whether the screen can show it as it is and the connection keeps up; unknowns count as yes. */
        fun suits(device: DeviceLimits, runtimeMinutes: Int?, connectionBps: Long?): Boolean =
            height <= device.maxHeight &&
                (!dolbyVision || hdr || device.dolbyVisionScreen) &&
                !isTooHeavy(runtimeMinutes, connectionBps)

        fun showsHdrOn(device: DeviceLimits): Boolean = hdr || (dolbyVision && device.dolbyVisionScreen)

        /** Upscaled, squeezed by a group known for it, or too small for what its label says. */
        fun isDoubtful(runtimeMinutes: Int?): Boolean {
            if (poorlyMade) return true
            val bps = averageBps(runtimeMinutes) ?: return false
            val leastMbps = when {
                height >= 2160 -> origin.min4k
                // The newer codecs need about half as much; 4K always has one of them.
                height >= 1080 -> if ((hevc || av1) && origin != Origin.REMUX) origin.min1080p / 2 else origin.min1080p
                else -> return false
            }
            return bps < leastMbps * 1_000_000
        }

        private fun isTooHeavy(runtimeMinutes: Int?, connectionBps: Long?): Boolean {
            val bps = averageBps(runtimeMinutes) ?: return false
            return connectionBps != null && bps > connectionBps * CONNECTION_SHARE
        }

        private fun averageBps(runtimeMinutes: Int?): Double? =
            if (bytes == null || runtimeMinutes == null || runtimeMinutes <= 0) null
            else bytes * 8.0 / (runtimeMinutes * 60.0)
    }

    private fun factsOf(stream: Stream, locale: Locale): Facts {
        val raw = stream.clientResolve?.stream?.raw
        val parsed = raw?.parsed
        // The file extension goes: ".ts" is a container, "TS" a cinema recording.
        val filename = (stream.behaviorHints?.filename ?: raw?.filename ?: stream.clientResolve?.filename)
            ?.replace(EXTENSION, "")
        val shown = listOfNotNull(stream.name, stream.title, stream.description).joinToString("\n")
        val text = listOfNotNull(shown, filename, parsed?.quality, parsed?.codec, parsed?.hdr?.joinToString(" "))
            .joinToString("\n")
        return Facts(
            height = resolutionOf(stream),
            bytes = stream.behaviorHints?.videoSize?.takeIf { it > 0 }
                ?: raw?.size?.takeIf { it > 0 }
                ?: stream.debridCacheStatus?.cachedSize?.takeIf { it > 0 }
                ?: bytesIn(shown),
            hdr = HDR.containsMatchIn(text),
            dolbyVision = DOLBY_VISION.containsMatchIn(text),
            hevc = HEVC.containsMatchIn(text),
            av1 = AV1.containsMatchIn(text),
            cinemaRecording = CINEMA.containsMatchIn(text) || CINEMA_SHORT.containsMatchIn(text),
            needsDownload = DOWNLOAD.containsMatchIn(stream.name.orEmpty()),
            origin = originIn(text),
            poorlyMade = SQUEEZING_GROUP.containsMatchIn(text) || UPSCALED.containsMatchIn(text),
            subtitles = { listOfNotNull(shown, filename).any { hasSubtitlesIn(it, locale) } }
        )
    }

    private fun originIn(text: String): Origin = when {
        REMUX.containsMatchIn(text) -> Origin.REMUX
        BLURAY.containsMatchIn(text) -> Origin.BLURAY
        WEBRIP.containsMatchIn(text) -> Origin.WEBRIP
        WEB_DL.containsMatchIn(text) || WEB_SHORT.containsMatchIn(text) -> Origin.WEB_DL
        else -> Origin.OTHER
    }

    /** The height of the picture (2160, 1080…) as measured or written on the source; 0 when unknown. */
    fun resolutionOf(stream: Stream): Int {
        stream.verifiedHeight?.let { return it }
        stream.qualityValue.takeIf { it > 0 }?.let { return it }
        val raw = stream.clientResolve?.stream?.raw
        return heightIn(raw?.parsed?.resolution) ?: heightIn(stream.quality) ?: heightIn(stream.name)
            ?: heightIn(
                (stream.behaviorHints?.filename ?: raw?.filename ?: stream.clientResolve?.filename)?.replace(EXTENSION, "")
            )
            ?: heightIn(stream.title) ?: heightIn(stream.description) ?: 0
    }

    private fun heightIn(text: String?): Int? {
        val match = RESOLUTION.find(text ?: return null)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: return null
        return if (match == "4k" || match == "uhd") 2160 else match.toIntOrNull()
    }

    private fun bytesIn(text: String): Long? {
        val match = SIZE.find(text) ?: return null
        val amount = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return (amount * if (match.groupValues[2].startsWith("g", ignoreCase = true)) GB else GB / 1024).toLong()
    }

    /**
     * True when [text] names subtitles in [locale]'s language: "TR.SUB", "Subs: EN, TR",
     * "Türkçe altyazı". Only languages written right beside the subtitle word count, so an audio
     * language elsewhere in the name does not.
     */
    internal fun hasSubtitlesIn(text: String, locale: Locale): Boolean {
        if (SUBTITLE_HINTS.none { text.contains(it, ignoreCase = true) }) return false
        val wanted = namesOf(locale)
        return text.lines().any { line ->
            val words = WORD.findAll(line.lowercase(Locale.ROOT).withFlagsAsCodes()).map { it.value }.toList()
            words.indices.any { index ->
                if (words[index] !in SUBTITLE_WORDS) return@any false
                val before = words.subList(0, index).takeLastWhile { it in languageNames || it in wanted }
                val rest = words.subList(index + 1, words.size)
                val after = rest.takeWhile { it in languageNames || it in wanted }
                // "EN.Sub.TR.Dub": the languages after the word belong to the audio.
                val afterIsAudio = rest.getOrNull(after.size) in AUDIO_WORDS
                before.any { it in wanted } || (!afterIsAudio && after.any { it in wanted })
            }
        }
    }

    private fun namesOf(locale: Locale): Set<String> = buildSet {
        add(locale.language.lowercase(Locale.ROOT))
        runCatching { locale.isO3Language }.getOrNull()?.takeIf { it.isNotBlank() }?.let { add(it.lowercase(Locale.ROOT)) }
        add(locale.getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT))
        add(locale.getDisplayLanguage(locale).lowercase(Locale.ROOT))
        if (locale.language == "tr") add("turkce")
        if (locale.language == "en") addAll(listOf("gb", "us"))
    }

    /** Turns a flag into its country's two letters. */
    private fun String.withFlagsAsCodes(): String {
        if (!contains('\uD83C')) return this
        return FLAG.replace(this) { match ->
            val letters = match.value.codePoints().toArray().map { 'a' + (it - 0x1F1E6) }
            " ${letters.joinToString("")} "
        }
    }

    private val languageNames: Set<String> by lazy {
        buildSet {
            Locale.getISOLanguages().forEach { code ->
                val language = Locale.forLanguageTag(code)
                add(code)
                runCatching { language.isO3Language }.getOrNull()?.let { add(it) }
                add(language.getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT))
            }
            addAll(listOf("gb", "us", "multi", "ger", "fre", "dut", "gre", "chi", "cze", "rum", "per"))
        }
    }

    private val SUBTITLE_WORDS = setOf(
        "sub", "subs", "subbed", "subtitle", "subtitles", "altyazı", "altyazi", "altyazılı", "altyazili", "💬"
    )
    private val SUBTITLE_HINTS = listOf("sub", "altyaz", "💬")
    private val AUDIO_WORDS = setOf("dub", "dubbed", "dual", "audio", "dublaj", "ses")
    private val WORD = Regex("[\\p{L}\\p{M}\\d]+|💬")
    private val FLAG = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}")
    private val EXTENSION = Regex("\\.[A-Za-z0-9]{2,4}$")
    private val RESOLUTION = Regex("(?<![A-Za-z0-9])(4k|uhd|2160|1440|1080|720|576|480|360)(?:[pi])?(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val SIZE = Regex("(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)(?![A-Za-z/])", RegexOption.IGNORE_CASE)
    private val HDR = Regex("(?<![A-Za-z0-9])(hdr|hdr10|hdr10\\+|hdr10plus|hlg)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val DOLBY_VISION = Regex("(?<![A-Za-z0-9])(dv|dovi|dolby[ ._-]?vision)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val HEVC = Regex("(?<![A-Za-z0-9])(hevc|[hx][ .]?265)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val AV1 = Regex("(?<![A-Za-z0-9])av1(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val CINEMA = Regex("(?<![A-Za-z0-9])(hd-?cam|cam-?rip|hd-?ts|telesync|hd-?tc|telecine)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    // Upper case only: "Cam" is also a film.
    private val CINEMA_SHORT = Regex("(?<![A-Za-z0-9])(CAM|TS|TC)(?![A-Za-z0-9])")
    private val REMUX = Regex("(?<![A-Za-z0-9])(bd-?)?remux(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val BLURAY = Regex("(?<![A-Za-z0-9])(blu[ ._-]?ray|bd-?rip|br-?rip)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val WEBRIP = Regex("(?<![A-Za-z0-9])web[ ._-]?rip(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val WEB_DL = Regex("(?<![A-Za-z0-9])web[ ._-]?dl(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    // Upper case only: "Web" is also a word in titles.
    private val WEB_SHORT = Regex("(?<![A-Za-z0-9])WEB(?![A-Za-z0-9])")
    private val SQUEEZING_GROUP = Regex("(?<![A-Za-z0-9])(yts|yify|megusta|axxo|msd|mhd|nhd|nsd)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val UPSCALED = Regex("(?<![A-Za-z0-9])(ai[ ._-]?)?(upscaled?|ai[ ._-]?enhanced)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val DOWNLOAD = Regex("(?<![A-Za-z])(download|uncached)(?![A-Za-z])|[⏳⬇]", RegexOption.IGNORE_CASE)
}
