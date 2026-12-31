// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import org.junit.Assert.assertArrayEquals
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

    @Test
    fun picturesThatCannotBeComparedAreNoMovement() {
        val detector = MotionDetector(MotionDetector.HIGH)
        assertFalse(detector.feed(IntArray(0)))
        assertFalse(detector.feed(IntArray(0)))
        assertFalse(detector.feed(flat(10)))
        // Another size, as after the camera was changed: nothing to compare with, and no crash.
        assertFalse(detector.feed(IntArray(7) { 255 }))
        assertFalse(detector.feed(flat(200)))
        assertFalse(detector.feed(flat(200)))
        assertTrue(detector.feed(withBlock(200, 20, 0)))
    }

    @Test
    fun fromBlackToWhiteAndBackIsNoMovement() {
        for (sensitivity in listOf(MotionDetector.LOW, MotionDetector.MEDIUM, MotionDetector.HIGH, 0, -1, 99)) {
            val detector = MotionDetector(sensitivity)
            detector.feed(flat(0))
            assertFalse(detector.feed(flat(255)))
            assertFalse(detector.feed(flat(0)))
            assertEquals(0, detector.lastChanged)
        }
    }

    @Test
    fun anUnknownSensitivityIsTheMiddleOne() {
        fun changedCellsNeeded(sensitivity: Int) = (1..size).first { cells ->
            MotionDetector(sensitivity).run {
                feed(flat(100))
                feed(withBlock(100, cells, 200))
            }
        }
        assertEquals(changedCellsNeeded(MotionDetector.MEDIUM), changedCellsNeeded(0))
        assertEquals(changedCellsNeeded(MotionDetector.MEDIUM), changedCellsNeeded(Int.MAX_VALUE))
        assertTrue(changedCellsNeeded(MotionDetector.HIGH) < changedCellsNeeded(MotionDetector.MEDIUM))
        assertTrue(changedCellsNeeded(MotionDetector.MEDIUM) < changedCellsNeeded(MotionDetector.LOW))
    }

    @Test
    fun aPictureTooSmallOrCutShortGivesAnEmptyGrid() {
        val empty = IntArray(MotionDetector.GRID_WIDTH * MotionDetector.GRID_HEIGHT)
        assertArrayEquals(empty, MotionDetector.grid(ByteBuffer.allocate(0), 0, 0, 0))
        assertArrayEquals(empty, MotionDetector.grid(ByteBuffer.allocate(15 * 11), 15, 15, 11))
        assertArrayEquals(empty, MotionDetector.grid(ByteBuffer.allocate(0), 640, 640, 480))
        // Half the picture is missing: the cells that are there are right, the others empty.
        val half = ByteBuffer.wrap(ByteArray(32 * 12) { 200.toByte() })
        val cells = MotionDetector.grid(half, 32, 32, 24)
        assertEquals(200, cells[0])
        assertEquals(200, cells[5 * MotionDetector.GRID_WIDTH + 15])
        assertEquals(0, cells[6 * MotionDetector.GRID_WIDTH])
        assertEquals(0, cells.last())
    }

    @Test
    fun theBrightestPictureStaysWithinTheScale() {
        val white = ByteBuffer.wrap(ByteArray(1920 * 1080) { 0xFF.toByte() })
        assertTrue(MotionDetector.grid(white, 1920, 1920, 1080).all { it == 255 })
    }
}
