// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class RestScreenTest {
    @Test
    fun theClockStandsAtEightPlacesAroundTheMiddle() {
        assertEquals(DpOffset((-9).dp, (-4).dp), burnInShift(0))
        assertEquals(DpOffset(9.dp, (-4).dp), burnInShift(3))
        assertEquals(DpOffset((-9).dp, 4.dp), burnInShift(4))
        assertEquals(DpOffset(9.dp, 4.dp), burnInShift(7))
        assertEquals(burnInShift(0), burnInShift(8))
        assertEquals(burnInShift(3), burnInShift(59))
    }
}
