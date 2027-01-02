// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

/**
 * Which buttons of the head line are shown as they are, by their place in [widths]: all of them if they fit into
 * [room], otherwise as many as fit beside the button that opens the rest as a menu, which is [more] wide. Those
 * go first whose number in [ranks] is highest. No button is ever squeezed: a word cut short says nothing.
 */
internal fun shownInBar(widths: List<Int>, ranks: List<Int>, more: Int, room: Int): Set<Int> {
    val shown = widths.indices.toMutableSet()
    if (widths.sum() <= room) return shown
    for (index in widths.indices.sortedByDescending { ranks[it] }) {
        if (shown.sumOf { widths[it] } + more <= room) break
        shown -= index
    }
    return shown
}
