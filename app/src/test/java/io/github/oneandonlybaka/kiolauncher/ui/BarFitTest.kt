// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import io.github.oneandonlybaka.kiolauncher.ui.home.shownInBar
import org.junit.Assert.assertEquals
import org.junit.Test

class BarFitTest {
    private val widths = listOf(100, 120, 60, 80)
    private val ranks = listOf(0, 1, 3, 2)

    @Test
    fun `all are shown where they fit, and the menu needs no room then`() {
        assertEquals(setOf(0, 1, 2, 3), shownInBar(widths, ranks, more = 40, room = 360))
    }

    @Test
    fun `the least important go into the menu first`() {
        assertEquals(setOf(0, 1, 3), shownInBar(widths, ranks, more = 40, room = 359))
        assertEquals(setOf(0, 1), shownInBar(widths, ranks, more = 40, room = 339))
        assertEquals(setOf(0), shownInBar(widths, ranks, more = 40, room = 259))
    }

    @Test
    fun `with no room at all only the menu is left`() {
        assertEquals(emptySet<Int>(), shownInBar(widths, ranks, more = 40, room = 139))
        assertEquals(emptySet<Int>(), shownInBar(widths, ranks, more = 40, room = 0))
    }
}
