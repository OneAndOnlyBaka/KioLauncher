// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.media

/** How the pictures of one page lie beside and below each other. */
data class GridShape(val columns: Int, val rows: Int) {
    val places get() = columns * rows

    companion object {
        /** More streams at once than this are too much for a small tablet, and too small to see anything on. */
        const val MAX_PLACES = 4

        /** Narrower than this, in dp, a picture is of little use; it goes to another page instead. */
        const val MIN_WIDTH = 320f
        private const val ASPECT = 16f / 9

        private val SHAPES = listOf(1 to 1, 2 to 1, 1 to 2, 3 to 1, 1 to 3, 2 to 2, 4 to 1, 1 to 4).map { (columns, rows) -> GridShape(columns, rows) }

        /**
         * The shape for [count] pictures on [width] × [height] dp: as many of them at once as stay large enough,
         * and of the shapes that hold these the one in which they are largest.
         */
        fun of(count: Int, width: Float, height: Float): GridShape {
            fun shown(shape: GridShape) = minOf(shape.places, count)
            fun size(shape: GridShape) = minOf(width / shape.columns, height / shape.rows * ASPECT)
            return SHAPES.filter { it.places <= MAX_PLACES && (it.places == 1 || size(it) >= MIN_WIDTH) }
                .maxWith(compareBy({ shown(it) }, { size(it) }, { -it.places }))
        }
    }
}
