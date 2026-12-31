// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.content.Context

/**
 * One place in the grid. [run] shows its picture or stream, no larger than the given number of pixels, until it
 * breaks off or is cancelled.
 */
class Tile(
    /** What stays the same while the picture may go on, wherever the tile moves. */
    val key: String,
    val label: String,
    val run: suspend (context: Context, longest: Int, show: (Shown) -> Unit) -> Unit,
)
