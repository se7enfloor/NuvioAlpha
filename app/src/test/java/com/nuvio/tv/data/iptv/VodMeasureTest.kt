package com.nuvio.tv.data.iptv

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VodMeasureTest {
    private fun bytes(vararg parts: ByteArray) = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun int(v: Int): ByteArray = ByteBuffer.allocate(4).putInt(v).array()

    private fun ebml(id: String, data: ByteArray) =
        bytes(hex(id), int(0x10000000 or data.size), data)

    private fun mkv(width: Int, height: Int): ByteArray {
        val sound = ebml("AE", ebml("83", hex("02")))
        val video = ebml("AE", bytes(ebml("83", hex("01")), ebml("E0", bytes(ebml("B0", int(width)), ebml("BA", int(height))))))
        return bytes(
            ebml("1A45DFA3", ebml("4282", "matroska".toByteArray())),
            hex("18538067"), hex("01FFFFFFFFFFFFFF"),
            ebml("1549A966", ByteArray(40)),
            ebml("1654AE6B", bytes(sound, video)),
            ebml("1F43B675", ByteArray(2_000))
        )
    }

    private fun box(type: String, data: ByteArray) = bytes(int(8 + data.size), type.toByteArray(), data)
    private fun track(width: Int, height: Int, version: Int = 0) = box(
        "trak",
        box("tkhd", bytes(byteArrayOf(version.toByte(), 0, 0, 3), ByteArray((if (version == 1) 32 else 20) + 52), int(width shl 16), int(height shl 16)))
    )
    private val ftyp = box("ftyp", ByteArray(16))
    private fun moov(vararg tracks: ByteArray) = box("moov", bytes(box("mvhd", ByteArray(100)), *tracks))

    private fun sizeOf(file: ByteArray) = (VideoHead.read(file) as? VideoHead.Result.Found)?.size

    @Test
    fun `reads the picture size of an mkv`() {
        assertEquals(PictureSize(3840, 1608), sizeOf(mkv(3840, 1608)))
        // Cut off inside the first cluster, as a fetched head is.
        assertEquals(PictureSize(1920, 1080), sizeOf(mkv(1920, 1080).let { it.copyOf(it.size - 1_500) }))
    }

    @Test
    fun `reads the picture size of an mp4 past its sound track`() {
        assertEquals(PictureSize(3840, 2160), sizeOf(bytes(ftyp, moov(track(0, 0), track(3840, 2160, version = 1)))))
    }

    @Test
    fun `other and broken files stay unknown`() {
        assertEquals(VideoHead.Result.Unknown, VideoHead.read("<html>not found at all</html>".toByteArray()))
        assertEquals(VideoHead.Result.Unknown, VideoHead.read(ByteArray(0)))
        assertEquals(VideoHead.Result.Unknown, VideoHead.read(ByteArray(5_000) { 0x47 }))
        val file = mkv(3840, 2160)
        for (length in 0..file.size) VideoHead.read(file.copyOf(length))
        val mp4 = bytes(ftyp, moov(track(3840, 2160)))
        for (length in 0..mp4.size) VideoHead.read(mp4.copyOf(length))
    }

    @Test
    fun `asks only for the start, and for the index of an mp4 that keeps it at the end`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            val media = 5_000_000
            val head = bytes(ftyp, int(media), "mdat".toByteArray(), ByteArray(1_000))
            server.enqueue(MockResponse.Builder().code(206).body(Buffer().write(head)).build())
            server.enqueue(MockResponse.Builder().code(206).body(Buffer().write(moov(track(3840, 2160)))).build())
            val measure = VodMeasure(OkHttpClient())
            assertEquals(PictureSize(3840, 2160), measure.pictureSize(server.url("/a.mp4").toString(), "ua"))
            assertEquals("bytes=0-262143", server.takeRequest().headers["Range"])
            assertEquals("bytes=${ftyp.size + media}-${ftyp.size + media + 262143}", server.takeRequest().headers["Range"])

            server.enqueue(MockResponse.Builder().code(458).build())
            assertNull(measure.pictureSize(server.url("/b.mkv").toString(), "ua"))
        } finally {
            server.close()
        }
    }
}
