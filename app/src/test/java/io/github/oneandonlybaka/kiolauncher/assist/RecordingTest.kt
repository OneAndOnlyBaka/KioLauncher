// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingTest {
    @Test
    fun samplesAreReadLowByteFirstWithTheirSign() {
        val bytes = byteArrayOf(0x00, 0x00, 0x01, 0x00, 0xFF.toByte(), 0x7F, 0x00, 0x80.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x34, 0x12)
        assertEquals(listOf<Short>(0, 1, Short.MAX_VALUE, Short.MIN_VALUE, -1, 0x1234), List(bytes.size / 2) { bytes.sample(it) })
    }
}
