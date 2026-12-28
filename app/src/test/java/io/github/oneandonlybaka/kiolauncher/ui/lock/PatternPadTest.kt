// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PatternPadTest {
    private val cell = 100f

    @Test
    fun dotsAreCountedRowByRow() {
        assertEquals(0, patternDotAt(Offset(50f, 50f), cell))
        assertEquals(2, patternDotAt(Offset(250f, 50f), cell))
        assertEquals(3, patternDotAt(Offset(50f, 150f), cell))
        assertEquals(4, patternDotAt(Offset(150f, 150f), cell))
        assertEquals(8, patternDotAt(Offset(250f, 250f), cell))
    }

    @Test
    fun aFingerNearADotTakesItAndOneBetweenDotsTakesNone() {
        assertEquals(4, patternDotAt(Offset(180f, 150f), cell))
        assertNull(patternDotAt(Offset(183f, 150f), cell))
        assertNull(patternDotAt(Offset(100f, 100f), cell))
        assertNull(patternDotAt(Offset(-40f, 50f), cell))
    }
}
