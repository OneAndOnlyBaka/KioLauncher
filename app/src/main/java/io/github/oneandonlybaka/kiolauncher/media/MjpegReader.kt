// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Takes the pictures out of an MJPEG stream (`multipart/x-mixed-replace`). Cameras differ in how they write the
 * boundary and whether they give a length, so a line that begins with two dashes counts as the boundary, and a part
 * without a length ends at the end mark of its JPEG.
 */
class MjpegReader(private val input: InputStream, private val maxBytes: Int = MAX_FRAME_BYTES) {
    /** The next picture as it was sent; null at the end of the stream. */
    fun next(): ByteArray? {
        while (true) {
            val line = line() ?: return null
            if (!line.startsWith("--")) continue
            val length = headers() ?: return null
            return if (length > 0) exactly(length) else untilEndOfJpeg()
        }
    }

    /** Reads to the empty line; the length given on the way, or 0, or null at the end of the stream. */
    private fun headers(): Int? {
        var length = 0
        repeat(MAX_HEADERS) {
            val line = line() ?: return null
            if (line.isEmpty()) return length
            if (line.startsWith(LENGTH, ignoreCase = true)) {
                length = line.substring(LENGTH.length).trim().toIntOrNull() ?: 0
                if (length !in 0..maxBytes) throw IOException("picture too large")
            }
        }
        throw IOException("not a stream of pictures")
    }

    private fun line(): String? {
        val text = StringBuilder()
        while (true) {
            val char = input.read()
            if (char < 0) return null
            if (char == '\n'.code) return text.toString().trimEnd('\r')
            // The rest of a picture that was not read to its end may look like a very long line.
            if (text.length < MAX_LINE) text.append(char.toChar())
        }
    }

    private fun exactly(length: Int): ByteArray {
        val bytes = ByteArray(length)
        var done = 0
        while (done < length) {
            val read = input.read(bytes, done, length - done)
            if (read < 0) throw EOFException()
            done += read
        }
        return bytes
    }

    private fun untilEndOfJpeg(): ByteArray {
        val bytes = ByteArrayOutputStream()
        var before = 0
        while (true) {
            val now = input.read()
            if (now < 0) throw EOFException()
            bytes.write(now)
            // Within the picture an FF is always followed by something else.
            if (before == 0xFF && now == END_OF_IMAGE) return bytes.toByteArray()
            if (bytes.size() > maxBytes) throw IOException("picture too large")
            before = now
        }
    }

    companion object {
        const val MAX_FRAME_BYTES = 4 * 1024 * 1024
        private const val MAX_HEADERS = 30
        private const val MAX_LINE = 1024
        private const val LENGTH = "content-length:"
        private const val END_OF_IMAGE = 0xD9
    }
}
