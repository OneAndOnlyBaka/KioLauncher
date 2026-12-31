// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Gives only the first [left] bytes of [input], and complains if it ends before. */
internal class Limited(private val input: InputStream, private var left: Long) : InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(to: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left <= 0) return -1
        val got = input.read(to, offset, minOf(length.toLong(), left).toInt())
        if (got < 0) throw IOException("the rest is missing")
        left -= got
        return got
    }
}

/**
 * Reads a `multipart/form-data` form while it arrives, so that many photos can come at once without
 * ever lying in memory together.
 */
internal class Multipart(private val input: InputStream, boundary: String, size: Int = BUFFER) {
    private val delimiter = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)
    // Room for a whole boundary line, so that it can always be judged in one piece.
    private val buffer = ByteArray(maxOf(size, delimiter.size * 2 + LINE_REST))
    private var start = 0
    private var end = 0

    init {
        // The first boundary has no line break before it; with one it looks like all others.
        "\r\n".forEach { buffer[end++] = it.code.toByte() }
    }

    /** Something is left of the current part; at first that is what may stand before the first one. */
    private var inPart = true

    /** Whether the last part ended with a boundary, rather than with everything. */
    private var found = false

    /** The name of the next file sent in the field [field]; null if there is none left. */
    fun nextFile(field: String): String? {
        while (true) {
            if (inPart) copy(null, Long.MAX_VALUE)
            if (!found) return null
            val head = head() ?: return null
            inPart = true
            val disposition = head.lines().firstOrNull { it.startsWith("content-disposition:", ignoreCase = true) } ?: continue
            if (value(disposition, "name") == field) value(disposition, "filename")?.let { return it }
        }
    }

    /**
     * Writes the current part to [out], or only passes over it. False if it is incomplete or larger
     * than [most]; it has then been passed over all the same.
     */
    fun copy(out: OutputStream?, most: Long): Boolean {
        inPart = false
        found = false
        var length = 0L
        while (true) {
            val at = find()
            // All but what may be the beginning of a boundary.
            val sure = if (at >= 0) at - start else maxOf(0, end - start - delimiter.size + 1)
            length += sure
            if (out != null && length <= most) out.write(buffer, start, sure)
            start += sure
            if (at >= 0) {
                val behind = start + delimiter.size
                val lineEnd = lineEnd(behind)
                if (lineEnd == UNDECIDED && fill()) continue
                // A form that ends inside its last boundary: the part before it is whole.
                start = when {
                    lineEnd == UNDECIDED -> end
                    // The two dashes of the last boundary are left for whoever reads on.
                    buffer[behind] == DASH -> behind
                    else -> lineEnd
                }
                found = true
                return length <= most
            }
            if (!fill()) return false
        }
    }

    /** The lines that begin a part; null behind the last one, or if they are too long to be any. */
    private fun head(): String? {
        val bytes = ByteArrayOutputStream()
        var matched = 0
        while (matched < HEAD_END.length) {
            if (start == end && !fill()) return null
            val byte = buffer[start++].toInt()
            bytes.write(byte)
            matched = if (byte == HEAD_END[matched].code) matched + 1 else if (byte == '\r'.code) 1 else 0
            // Two dashes behind a boundary say that it was the last.
            if (bytes.size() == 2 && matched != 2 || bytes.size() > MAX_HEAD) return null
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private fun fill(): Boolean {
        if (start > 0) {
            System.arraycopy(buffer, start, buffer, 0, end - start)
            end -= start
            start = 0
        }
        val got = input.read(buffer, end, buffer.size - end)
        if (got > 0) end += got
        return got > 0
    }

    /** Where the next boundary line begins, or one that may still become one with what arrives next; -1 if there is none. */
    private fun find(): Int {
        for (at in start..end - delimiter.size) {
            var same = 0
            while (same < delimiter.size && buffer[at + same] == delimiter[same]) same++
            if (same == delimiter.size && lineEnd(at + same) != NO_BOUNDARY) return at
        }
        return -1
    }

    /**
     * Where the line break behind a boundary is, if what stands [from] there on is the rest of a boundary line: two
     * dashes or none, blanks or none, the line break. Anything else makes it a line of the part that only begins
     * like the boundary. [UNDECIDED] while the rest has not arrived.
     */
    private fun lineEnd(from: Int): Int {
        var at = from
        if (at < end && buffer[at] == DASH) {
            if (at + 1 == end) return UNDECIDED
            if (buffer[at + 1] != DASH) return NO_BOUNDARY
            at += 2
        }
        val blanks = at
        while (at < end && (buffer[at] == SPACE || buffer[at] == TAB)) {
            if (++at - blanks > MAX_BLANKS) return NO_BOUNDARY
        }
        return when {
            at == end -> UNDECIDED
            buffer[at] != RETURN -> NO_BOUNDARY
            at + 1 == end -> UNDECIDED
            buffer[at + 1] == NEWLINE -> at
            else -> NO_BOUNDARY
        }
    }

    private fun value(disposition: String, name: String): String? =
        Regex(";\\s*$name=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(disposition)?.groupValues?.get(1)

    companion object {
        private const val BUFFER = 64 * 1024
        private const val MAX_HEAD = 4 * 1024
        private const val HEAD_END = "\r\n\r\n"
        private const val MAX_BLANKS = 32

        /** What can follow the boundary in its line: two dashes, the blanks, the line break. */
        private const val LINE_REST = 2 + MAX_BLANKS + 2
        private const val NO_BOUNDARY = -1
        private const val UNDECIDED = -2
        private const val DASH = '-'.code.toByte()
        private const val SPACE = ' '.code.toByte()
        private const val TAB = '\t'.code.toByte()
        private const val RETURN = '\r'.code.toByte()
        private const val NEWLINE = '\n'.code.toByte()

        /** The boundary named in the request's head; null if it is no such form. */
        fun boundary(request: HttpRequest): String? =
            request.headers["content-type"]?.takeIf { it.startsWith("multipart/form-data", ignoreCase = true) }
                ?.substringAfter("boundary=", "")?.substringBefore(';')?.trim()?.trim('"')?.takeIf { it.length in 1..70 }
    }
}
