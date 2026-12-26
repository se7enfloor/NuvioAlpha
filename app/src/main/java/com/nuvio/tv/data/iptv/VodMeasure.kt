package com.nuvio.tv.data.iptv

import com.nuvio.tv.core.player.MatroskaAfrProbe
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A picture size, as written at the start of a video file. */
internal data class PictureSize(val width: Int, val height: Int)

/** Reads the picture size from the first bytes of an MKV / WebM or MP4 file, without playing it. */
internal object VideoHead {
    sealed interface Result {
        data class Found(val size: PictureSize) : Result
        /** The MP4 index is further on, at this offset of the file. */
        data class LooksAt(val offset: Long) : Result
        data object Unknown : Result
    }

    private const val TRACK_ENTRY = 0xAEL
    private const val VIDEO = 0xE0L
    private const val PIXEL_WIDTH = 0xB0L
    private const val PIXEL_HEIGHT = 0xBAL

    fun read(bytes: ByteArray): Result {
        val size = when {
            bytes.size < 12 -> null
            MatroskaAfrProbe.readElement(bytes, 0L)?.id == MatroskaAfrProbe.ID_EBML -> matroska(bytes)
            else -> return mp4(bytes)
        }
        return size?.let { Result.Found(it) } ?: Result.Unknown
    }

    private fun matroska(bytes: ByteArray): PictureSize? {
        val segmentAt = MatroskaAfrProbe.readElement(bytes, 0L)?.endExclusiveOrNull() ?: return null
        val segment = MatroskaAfrProbe.readElement(bytes, segmentAt)
            ?.takeIf { it.id == MatroskaAfrProbe.ID_SEGMENT } ?: return null
        children(bytes, segment.dataOffset, segment.endExclusiveOrNull()) { child ->
            if (child.id != MatroskaAfrProbe.ID_TRACKS) return@children
            children(bytes, child.dataOffset, child.endExclusiveOrNull()) { track ->
                if (track.id != TRACK_ENTRY) return@children
                children(bytes, track.dataOffset, track.endExclusiveOrNull()) { field ->
                    if (field.id != VIDEO) return@children
                    var width = 0
                    var height = 0
                    children(bytes, field.dataOffset, field.endExclusiveOrNull()) { value ->
                        when (value.id) {
                            PIXEL_WIDTH -> width = number(bytes, value)
                            PIXEL_HEIGHT -> height = number(bytes, value)
                        }
                    }
                    if (width > 0 && height > 0) return PictureSize(width, height)
                }
            }
        }
        return null
    }

    /** The elements from [start], as far as [bytes] go; the last one may be cut off. */
    private inline fun children(
        bytes: ByteArray,
        start: Long,
        end: Long?,
        action: (MatroskaAfrProbe.EbmlElement) -> Unit
    ) {
        val limit = minOf(end ?: Long.MAX_VALUE, bytes.size.toLong())
        var at = start
        while (at < limit) {
            val element = MatroskaAfrProbe.readElement(bytes, at) ?: return
            action(element)
            at = element.endExclusiveOrNull()?.takeIf { it > at } ?: return
        }
    }

    private fun number(bytes: ByteArray, element: MatroskaAfrProbe.EbmlElement): Int {
        val end = element.endExclusiveOrNull() ?: return 0
        if (element.dataSize !in 1L..4L || end > bytes.size) return 0
        var value = 0L
        for (i in element.dataOffset until end) value = value shl 8 or (bytes[i.toInt()].toLong() and 0xFF)
        return value.takeIf { it <= MAX_SIDE }?.toInt() ?: 0
    }

    private fun mp4(bytes: ByteArray): Result {
        var at = 0L
        while (at + 8 <= bytes.size) {
            val box = box(bytes, at) ?: return Result.Unknown
            if (box.type == "moov") {
                return movie(bytes, box)?.let { Result.Found(it) } ?: Result.Unknown
            }
            // Anything else at the start is not an MP4.
            if (at == 0L && box.type !in FIRST_BOXES) return Result.Unknown
            at = box.end
        }
        return if (at > bytes.size) Result.LooksAt(at) else Result.Unknown
    }

    private fun movie(bytes: ByteArray, moov: Box): PictureSize? {
        var at = moov.dataOffset
        while (at < moov.end) {
            val track = box(bytes, at) ?: return null
            if (track.type == "trak") {
                val header = box(bytes, track.dataOffset)?.takeIf { it.type == "tkhd" }
                trackSize(bytes, header)?.let { return it }
            }
            at = track.end
        }
        return null
    }

    /** Null for a track without a picture (sound, subtitles). */
    private fun trackSize(bytes: ByteArray, header: Box?): PictureSize? {
        val start = header?.dataOffset?.takeIf { it < bytes.size } ?: return null
        // Version and flags, the times (longer in version 1), then layer, volume and the matrix.
        val sizeAt = start + 4 + (if (bytes[start.toInt()].toInt() == 1) 32 else 20) + 52
        if (sizeAt + 8 > bytes.size) return null
        // 16.16 fixed point.
        val width = (uint32(bytes, sizeAt) shr 16).toInt()
        val height = (uint32(bytes, sizeAt + 4) shr 16).toInt()
        return if (width > 0 && height > 0) PictureSize(width, height) else null
    }

    private class Box(val type: String, val dataOffset: Long, val end: Long)

    private fun box(bytes: ByteArray, at: Long): Box? {
        if (at < 0 || at + 8 > bytes.size) return null
        val type = String(bytes, at.toInt() + 4, 4, Charsets.ISO_8859_1)
        val short = uint32(bytes, at)
        val headerSize = if (short == 1L) 16 else 8
        val size = when (short) {
            0L -> return if (type == "moov") Box(type, at + 8, Long.MAX_VALUE) else null
            1L -> if (at + 16 > bytes.size) return null else (uint32(bytes, at + 8) shl 32) or uint32(bytes, at + 12)
            else -> short
        }
        if (size < headerSize || at > Long.MAX_VALUE - size) return null
        return Box(type, at + headerSize, at + size)
    }

    private fun uint32(bytes: ByteArray, at: Long): Long {
        val i = at.toInt()
        return (bytes[i].toLong() and 0xFF shl 24) or (bytes[i + 1].toLong() and 0xFF shl 16) or
            (bytes[i + 2].toLong() and 0xFF shl 8) or (bytes[i + 3].toLong() and 0xFF)
    }

    private const val MAX_SIDE = 16_384L
    private val FIRST_BOXES = setOf("ftyp", "free", "skip", "wide", "mdat", "styp")
}

/** Fetches just enough of a provider's file for [VideoHead]. One request at a time. */
internal class VodMeasure(private val http: OkHttpClient) {

    /** Null when the provider does not answer, or the file does not say. */
    suspend fun pictureSize(url: String, userAgent: String): PictureSize? {
        val head = fetch(url, userAgent, from = 0L) ?: return null
        return when (val result = VideoHead.read(head)) {
            is VideoHead.Result.Found -> result.size
            is VideoHead.Result.LooksAt ->
                (fetch(url, userAgent, result.offset)?.let { VideoHead.read(it) } as? VideoHead.Result.Found)?.size
            VideoHead.Result.Unknown -> null
        }
    }

    private suspend fun fetch(url: String, userAgent: String, from: Long): ByteArray? =
        suspendCancellableCoroutine { waiting ->
            val request = Request.Builder().url(url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=$from-${from + HEAD_BYTES - 1}")
                // The provider counts connections: this one must not linger.
                .header("Connection", "close")
                .build()
            val call = http.newCall(request)
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = waiting.resume(null)

                override fun onResponse(call: Call, response: Response) {
                    val bytes = try {
                        response.use {
                            // A server that ignores the range sends the whole file from its start.
                            if (it.code == 206 || (it.code == 200 && from == 0L)) {
                                val source = it.body.source()
                                source.request(HEAD_BYTES)
                                source.buffer.readByteArray(minOf(source.buffer.size, HEAD_BYTES))
                                    .also { _ -> call.cancel() }
                            } else {
                                null
                            }
                        }
                    } catch (_: IOException) {
                        null
                    }
                    waiting.resume(bytes)
                }
            })
        }

    companion object {
        private const val HEAD_BYTES = 256L * 1024L
    }
}
