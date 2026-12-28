// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import androidx.compose.ui.graphics.asImageBitmap
import io.github.oneandonlybaka.kiolauncher.R
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

/** Reads pictures no larger than they are needed: a camera's full one would take most of a small device's memory. */
object PhotoReader {
    /** The longer side of a print is never more than this part of the screen's. */
    private const val PART_OF_SCREEN = 0.5f
    private const val MAX_PIXELS = 250_000_000L

    /** For formats that may have to be unpacked as a whole before they can be made smaller. */
    private const val MAX_PIXELS_WHOLE = 60_000_000L
    private const val JPEG = "image/jpeg"

    /** Four bytes for each pixel are then an eighth of the device's memory. */
    private const val MEMORY_PER_PIXEL = 32
    private const val MAX_SEGMENTS = 1_000
    private const val SIZE_BYTES = 5
    private const val QUALITY = 88

    /** The longer side of the display. */
    fun screenSide(context: Context): Int = context.resources.displayMetrics.let { maxOf(it.widthPixels, it.heightPixels) }

    fun printSide(context: Context): Int = (screenSide(context) * PART_OF_SCREEN).roundToInt()

    /** The picture in the size of a print, with what is to be written on it; null if it cannot be read. */
    fun print(context: Context, source: ImageDecoder.Source, open: () -> InputStream?): Picture? {
        val image = read(context, source, open, printSide(context))?.asImageBitmap() ?: return null
        val names = PlaceNames { context.assets.open("places/$it") }
        return Picture(image, facts(open).caption(names, context.getString(R.string.ui_language)))
    }

    fun print(context: Context, file: File): Picture? = print(context, ImageDecoder.createSource(file)) { file.inputStream() }

    private fun facts(open: () -> InputStream?): PhotoFacts = try {
        open()?.buffered()?.use { PhotoFacts.read(it) }
    } catch (e: Exception) {
        // Another app's storage may throw anything; the picture itself is there.
        null
    } ?: PhotoFacts()

    fun read(context: Context, file: File, longest: Int, forStoring: Boolean = false): Bitmap? =
        read(context, ImageDecoder.createSource(file), { file.inputStream() }, longest, forStoring)

    /**
     * The picture, upright and at most [longest] pixels long; null if it cannot be read. [open] gives
     * the bytes of the same picture, to see how it is stored.
     */
    fun read(context: Context, source: ImageDecoder.Source, open: () -> InputStream?, longest: Int, forStoring: Boolean = false): Bitmap? = try {
        // This decoder turns the picture the way the camera was held and knows HEIC as well.
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (width, height) = info.size.width to info.size.height
            val inParts = info.mimeType == JPEG && open()?.use { isReadInParts(it.buffered()) } == true
            val most = if (inParts) MAX_PIXELS else minOf(MAX_PIXELS_WHOLE, memory(context) / MEMORY_PER_PIXEL)
            if (width.toLong() * height > most) throw IOException("Too large")
            if (forStoring) {
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // A JPEG has no transparent parts; they would turn black.
                decoder.setPostProcessor { canvas ->
                    canvas.drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER)
                    PixelFormat.OPAQUE
                }
            }
            val scale = longest.toFloat() / maxOf(width, height)
            if (scale < 1f) decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
    } catch (e: Exception) {
        // Whatever another app's storage throws, or a file that is no picture.
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun memory(context: Context): Long =
        ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo).totalMem

    /**
     * Whether a JPEG is stored line by line. One stored in several passes, each finer than the one
     * before or each with another colour, has to be held in memory as a whole, however small it is to be shown.
     */
    internal fun isReadInParts(jpeg: InputStream): Boolean {
        val data = DataInputStream(jpeg)
        if (data.readUnsignedShort() != 0xFFD8) return false
        var colours = 0
        repeat(MAX_SEGMENTS) {
            if (data.readUnsignedByte() != 0xFF) return false
            var marker = data.readUnsignedByte()
            while (marker == 0xFF) marker = data.readUnsignedByte()
            when (marker) {
                0xC0, 0xC1, 0xC4, 0xC8, 0xCC -> Unit
                // Any other way of storing it, or the end.
                in 0xC2..0xCF, 0xD9 -> return false
            }
            var left = data.readUnsignedShort() - 2
            if (left < 0) return false
            if (marker == 0xC0 || marker == 0xC1) {
                // Depth, height and width come before the number of colours.
                data.readFully(ByteArray(SIZE_BYTES))
                colours = data.readUnsignedByte()
                left -= SIZE_BYTES + 1
            }
            // The picture itself begins: with all its colours, or only with the first.
            if (marker == 0xDA) return colours > 0 && data.readUnsignedByte() == colours
            while (left > 0) left -= data.skipBytes(left).also { if (it <= 0) return false }
        }
        return false
    }

    /**
     * Writes the picture in [from] to [to], at most [longest] pixels long. Of what the camera noted
     * beside it only the day and roughly the place are kept. False if it is no picture or could not be stored; [to] is then as before.
     */
    fun shrink(context: Context, from: File, to: File, longest: Int, work: File): Boolean {
        val bitmap = read(context, from, longest, forStoring = true) ?: return false
        return try {
            // Of the formats Android 11 can compress to, this is the one it can also add the facts to.
            fun store() = work.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            // The picture is worth keeping without the facts too.
            val stored = store() && (facts { from.inputStream() }.writeTo(work) || store())
            stored && work.renameTo(to)
        } catch (e: IOException) {
            false
        } finally {
            bitmap.recycle()
            work.delete()
        }
    }
}
