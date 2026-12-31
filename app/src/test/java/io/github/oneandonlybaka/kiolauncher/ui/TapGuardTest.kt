// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapGuardTest {
    private val guard = TapGuard()

    @Test
    fun `a touch on buttons that have just appeared does not count`() {
        guard.changed(1000)
        guard.touched(1000 + TapGuard.SETTLE_MS - 1)
        assertFalse(guard.allows())
        guard.touched(1000 + TapGuard.SETTLE_MS)
        assertTrue(guard.allows())
    }

    @Test
    fun `a finger that lay on the button before it became another one does not count, however long it stays`() {
        guard.changed(0)
        guard.touched(5000)
        guard.changed(5100)
        assertFalse(guard.allows())
    }

    @Test
    fun `a press without a finger always counts`() {
        guard.changed(1000)
        assertTrue(guard.allows())
        guard.touched(1001)
        assertFalse(guard.allows())
        assertTrue("the refused touch is over", guard.allows())
    }

    @Test
    fun `buttons that move away from under the finger start anew, a slight shift does not matter`() {
        guard.placed(100f, 200f, 24f, 0)
        guard.placed(100f, 220f, 24f, 1000)
        guard.touched(1001)
        assertTrue(guard.allows())
        guard.placed(100f, 240f, 24f, 2000)
        guard.touched(2001)
        assertFalse("small steps add up", guard.allows())
    }

    @Test
    fun `two to a row, and the wide ones alone`() {
        fun rows(items: List<Int>, columns: Int = 2) = tileRows(items, columns) { it < 0 }
        assertEquals(emptyList<List<Int>>(), rows(emptyList()))
        assertEquals(listOf(listOf(1, 2), listOf(3)), rows(listOf(1, 2, 3)))
        assertEquals(listOf(listOf(1), listOf(-1), listOf(2, 3)), rows(listOf(1, -1, 2, 3)))
        assertEquals(listOf(listOf(-1), listOf(-2)), rows(listOf(-1, -2)))
        assertEquals(listOf(listOf(1, 2, 3, 4)), rows(listOf(1, 2, 3, 4), columns = 4))
    }
}
