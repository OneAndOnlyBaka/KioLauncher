// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import java.io.EOFException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoReaderTest {
    private fun inParts(vararg bytes: Int) = PhotoReader.isReadInParts(bytes.map { it.toByte() }.toByteArray().inputStream())
    private val note = intArrayOf(0xFF, 0xE1, 0, 5, 0xFF, 0xC0, 1)

    /** Three colours, with three bytes about each. */
    private fun frame(kind: Int) = intArrayOf(0xFF, kind, 0, 17, 8, 1, 0, 1, 0, 3) + IntArray(9)

    @Test
    fun tellsHowAJpegIsStored() {
        assertTrue(inParts(0xFF, 0xD8, *note, *frame(0xC0), 0xFF, 0xDA, 0, 12, 3))
        assertTrue(inParts(0xFF, 0xD8, *frame(0xC1), 0xFF, 0xC4, 0, 2, 0xFF, 0xFF, 0xDA, 0, 12, 3))
        assertFalse("one colour after the other", inParts(0xFF, 0xD8, *frame(0xC0), 0xFF, 0xDA, 0, 8, 1))
        assertFalse("several passes", inParts(0xFF, 0xD8, *note, *frame(0xC2)))
        assertFalse("no picture", inParts(0xFF, 0xD8, *note, 0xFF, 0xDA, 0, 2))
        assertFalse("not said how", inParts(0xFF, 0xD8, 0xFF, 0xE1, 0, 0))
        assertFalse("no JPEG", inParts(0x89, 0x50, 0x4E, 0x47))
        assertThrows(EOFException::class.java) { inParts(0xFF, 0xD8, *note) }
    }
}
