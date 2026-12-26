package com.nuvio.tv.core.sync.androidtv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val TAG = "TvChannelSync"

/**
 * Cards for the Android TV home screen with the title logo drawn on the art. The launcher shows one
 * picture per card and ignores the separate logo we send, so both are merged into one file here.
 * A card is made once per art and logo; [LauncherCardArtProvider] hands the files to the launcher.
 */
@Singleton
class LauncherCardArt @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Address of the finished card, or null when it can't be made (the plain art is used then). */
    suspend fun cardUri(backdropUrl: String, logoUrl: String): String? {
        val name = fileName(backdropUrl, logoUrl)
        val uri = "content://${context.packageName}$AUTHORITY_SUFFIX/$name"
        return try {
            val file = File(directory(context), name)
            if (file.isFile || compose(backdropUrl, logoUrl, file)) uri else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Launcher card art failed", e)
            null
        }
    }

    /** Deletes the cards that no program uses any more. */
    fun keepOnly(uris: Set<String>) {
        val names = uris.mapTo(HashSet()) { it.substringAfterLast('/') }
        directory(context).listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    private suspend fun compose(backdropUrl: String, logoUrl: String, target: File): Boolean {
        val logo = load(logoUrl, LOGO_MAX_WIDTH, LOGO_MAX_HEIGHT, Scale.FIT) ?: return false
        val art = load(backdropUrl, CARD_WIDTH, CARD_HEIGHT, Scale.FILL) ?: return false
        val card = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val temp = File.createTempFile("card", ".tmp", target.parentFile?.apply { mkdirs() })
        try {
            draw(Canvas(card), art, logo)
            val written = temp.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            return written && temp.renameTo(target)
        } finally {
            card.recycle()
            temp.delete()
        }
    }

    private suspend fun load(url: String, width: Int, height: Int, scale: Scale): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(width, height)
            .scale(scale)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        return (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
            ?.takeIf { it.width > 0 && it.height > 0 }
    }

    private fun draw(canvas: Canvas, art: Bitmap, logo: Bitmap) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val w = CARD_WIDTH.toFloat()
        val h = CARD_HEIGHT.toFloat()

        val fill = max(w / art.width, h / art.height)
        val cropW = (w / fill).roundToInt().coerceIn(1, art.width)
        val cropH = (h / fill).roundToInt().coerceIn(1, art.height)
        val left = (art.width - cropW) / 2
        val top = (art.height - cropH) / 2
        canvas.drawBitmap(art, Rect(left, top, left + cropW, top + cropH), RectF(0f, 0f, w, h), paint)

        val (logoW, logoH) = logoSize(logo.width.toFloat() / logo.height)
        val logoTop = h - LOGO_MARGIN - logoH
        // Starts a little above the logo, whatever its height, and ends as dark as the app's own cards.
        val shadeTop = max(0f, logoTop - h * 0.18f)
        val shade = Paint().apply {
            shader = LinearGradient(
                0f, shadeTop, 0f, h,
                intArrayOf(Color.TRANSPARENT, Color.argb(77, 0, 0, 0), Color.argb(191, 0, 0, 0)),
                floatArrayOf(0f, 0.4f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, shadeTop, w, h, shade)
        canvas.drawBitmap(logo, null, RectF(LOGO_MARGIN, logoTop, LOGO_MARGIN + logoW, logoTop + logoH), paint)
    }

    companion object {
        const val AUTHORITY_SUFFIX = ".launcherart"
        private const val CARD_WIDTH = 960
        private const val CARD_HEIGHT = 540
        private const val LOGO_MARGIN = 40f
        private const val LOGO_MAX_WIDTH = 500
        private const val LOGO_MAX_HEIGHT = 190
        private const val LOGO_AREA = 52_000f
        /** Part of the file name: raise it when the look changes, so old cards are made again. */
        private const val LOOK_VERSION = 1

        fun directory(context: Context): File = File(context.filesDir, "launcher_cards")

        /** Width and height of a logo: wide and tall logos cover about the same area. */
        internal fun logoSize(aspect: Float): Pair<Float, Float> {
            val height = min(sqrt(LOGO_AREA / aspect), min(LOGO_MAX_HEIGHT.toFloat(), LOGO_MAX_WIDTH / aspect))
            return height * aspect to height
        }

        internal fun fileName(backdropUrl: String, logoUrl: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest("$LOOK_VERSION\n$backdropUrl\n$logoUrl".toByteArray())
                .joinToString("") { "%02x".format(it) } + ".jpg"

        internal fun isCardName(name: String): Boolean = CARD_NAME.matches(name)

        private val CARD_NAME = Regex("[0-9a-f]{64}\\.jpg")
    }
}
