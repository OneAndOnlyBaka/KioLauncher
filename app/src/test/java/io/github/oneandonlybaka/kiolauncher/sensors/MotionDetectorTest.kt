// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class MotionDetectorTest {
    private val size = MotionDetector.GRID_WIDTH * MotionDetector.GRID_HEIGHT

    private fun flat(value: Int) = IntArray(size) { value }

    private fun withBlock(base: Int, cells: Int, value: Int) = IntArray(size) { if (it < cells) value else base }

    @Test
    fun firstPictureAndStillPictureAreNoMovement() {
        val detector = MotionDetector(MotionDetector.MEDIUM)
        assertFalse(detector.feed(flat(100)))
        assertFalse(detector.feed(flat(100)))
        assertFalse(detector.feed(IntArray(size) { 100 + it % 3 }))
    }

    @Test
    fun wholePictureBrighterIsNoMovement() {
        val detector = MotionDetector(MotionDetector.HIGH)
        detector.feed(flat(40))
        assertFalse(detector.feed(flat(160)))
    }

    @Test
    fun somethingEnteringIsMovement() {
        val detector = MotionDetector(MotionDetector.MEDIUM)
        detector.feed(flat(100))
        assertTrue(detector.feed(withBlock(100, 12, 40)))
        // It stays where it is: no movement any more.
        assertFalse(detector.feed(withBlock(100, 12, 40)))
    }

    @Test
    fun sensitivityDecidesOnSmallChanges() {
        fun moved(sensitivity: Int): Boolean {
            val detector = MotionDetector(sensitivity)
            detector.feed(flat(100))
            return detector.feed(withBlock(100, 3, 120))
        }
        assertTrue(moved(MotionDetector.HIGH))
        assertFalse(moved(MotionDetector.MEDIUM))
        assertFalse(moved(MotionDetector.LOW))
    }

    @Test
    fun gridAveragesCellsAndSkipsRowPadding() {
        val width = 32
        val height = 24
        val stride = 40
        val buffer = ByteBuffer.allocate(stride * height)
        for (y in 0 until height) for (x in 0 until stride) {
            buffer.put(y * stride + x, (if (x >= width) 255 else if (x < 2 && y < 2) 200 else 10).toByte())
        }
        val grid = MotionDetector.grid(buffer, stride, width, height)
        assertEquals(size, grid.size)
        assertEquals(200, grid[0])
        assertEquals(10, grid[1])
        assertEquals(10, grid[size - 1])
    }
}
