// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MjpegReaderTest {
    private fun jpeg(vararg inside: Int) = (intArrayOf(0xFF, 0xD8) + inside + intArrayOf(0xFF, 0xD9)).map { it.toByte() }.toByteArray()
    private fun reader(vararg parts: Any, max: Int = 1000) = MjpegReader(
        ByteArrayInputStream(parts.fold(ByteArray(0)) { all, part -> all + (part as? ByteArray ?: part.toString().toByteArray(Charsets.ISO_8859_1)) }),
        max,
    )

    private val first = jpeg(1, 13, 10, 45, 45, 13, 10, 2)
    private val second = jpeg(3, 0xFF, 0, 4)

    @Test
    fun picturesWithTheirLength() {
        val reader = reader(
            "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${first.size}\r\n\r\n", first,
            "\r\n--frame\r\ncontent-length:${second.size}\r\n\r\n", second, "\r\n",
        )
        assertArrayEquals(first, reader.next())
        assertArrayEquals(second, reader.next())
        assertNull(reader.next())
    }

    @Test
    fun picturesWithoutALengthEndAtTheirMark() {
        val reader = reader("\r\n--x\nContent-Type: image/jpeg\n\n", first, "\n--x\nContent-Type: image/jpeg\n\n", second, "\n--x--\n")
        assertArrayEquals(first, reader.next())
        assertArrayEquals(second, reader.next())
        assertNull(reader.next())
    }

    @Test
    fun oneThatBreaksOffIsNotShown() {
        assertThrows(EOFException::class.java) { reader("--x\r\nContent-Length: 50\r\n\r\n", first).next() }
        assertThrows(EOFException::class.java) { reader("--x\r\n\r\n", first.copyOf(5)).next() }
        assertNull(reader("--x\r\nContent-Type: image/jpeg\r\n").next())
        assertNull(reader("").next())
    }

    @Test
    fun nothingIsReadWithoutEnd() {
        for (length in listOf("1001", "-1", "2147483647")) {
            assertThrows(IOException::class.java) { reader("--x\r\nContent-Length: $length\r\n\r\n", first).next() }
        }
        assertThrows(IOException::class.java) { reader("--x\r\n\r\n", ByteArray(2000), max = 1000).next() }
        // Larger than a number can be: read as if none was given, and held to the limit that way.
        assertThrows(IOException::class.java) { reader("--x\r\nContent-Length: 99999999999\r\n\r\n", ByteArray(2000), max = 1000).next() }
        assertThrows(IOException::class.java) { reader("--x\r\n" + "a: b\r\n".repeat(100)).next() }
    }
}
