// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Decides from one camera picture to the next whether something moved.
 *
 * Each picture is reduced to a coarse grid of brightness values, which is all that is kept, and
 * only until the next picture arrives. A change of the whole picture at once (a lamp switched on,
 * the camera adjusting its exposure) does not count; a few cells changing against the rest does.
 */
class MotionDetector(sensitivity: Int) {
    /** How much a cell has to change, in brightness steps of 0..255. */
    private val cellDelta = when (sensitivity) {
        LOW -> 26
        HIGH -> 9
        else -> 15
    }

    /** How many cells have to change. */
    private val minCells = when (sensitivity) {
        LOW -> 8
        HIGH -> 2
        else -> 4
    }

    private var previous: IntArray? = null

    /** How many cells changed in the last comparison; for tuning. */
    var lastChanged = 0
        private set

    /** Takes the grid of the next picture; true if it differs from the one before in the way movement does. */
    fun feed(grid: IntArray): Boolean {
        val before = previous
        previous = grid
        if (before == null || before.size != grid.size || grid.isEmpty()) return false
        val shift = (grid.sum() - before.sum()) / grid.size
        var changed = 0
        for (i in grid.indices) if (abs(grid[i] - before[i] - shift) > cellDelta) changed++
        lastChanged = changed
        return changed >= minCells
    }

    companion object {
        const val LOW = 1
        const val MEDIUM = 2
        const val HIGH = 3
        const val GRID_WIDTH = 16
        const val GRID_HEIGHT = 12

        /** Mean brightness of each grid cell of a picture's brightness plane. */
        fun grid(luma: ByteBuffer, rowStride: Int, width: Int, height: Int): IntArray {
            val cells = IntArray(GRID_WIDTH * GRID_HEIGHT)
            val cellWidth = width / GRID_WIDTH
            val cellHeight = height / GRID_HEIGHT
            if (cellWidth == 0 || cellHeight == 0) return cells
            // Every second pixel is plenty for an average.
            val step = if (cellWidth >= 8) 2 else 1
            for (cy in 0 until GRID_HEIGHT) {
                for (cx in 0 until GRID_WIDTH) {
                    var sum = 0
                    var count = 0
                    var y = cy * cellHeight
                    while (y < (cy + 1) * cellHeight) {
                        var x = cx * cellWidth
                        while (x < (cx + 1) * cellWidth) {
                            val index = y * rowStride + x
                            if (index < luma.limit()) {
                                sum += luma.get(index).toInt() and 0xff
                                count++
                            }
                            x += step
                        }
                        y += step
                    }
                    cells[cy * GRID_WIDTH + cx] = if (count == 0) 0 else sum / count
                }
            }
            return cells
        }
    }
}
