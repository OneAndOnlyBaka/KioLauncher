// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForestBoardTest {
    private val short = BoardLine("Alarm 6:30")

    @Test
    fun longWordsAndBarsNeedMoreRoom() {
        val long = BoardLine("The dishwasher is drying, please refill")
        val bar = short.copy(reading = Reading.Bar(0.5f, "50 %", countdown = false))
        assertTrue(boardHeight(listOf(long), 0) > boardHeight(listOf(short), 0))
        assertTrue(boardHeight(listOf(bar), 0) > boardHeight(listOf(short), 0))
    }

    @Test
    fun timersThatAreOnlyCountedTakeOneMoreLine() {
        assertEquals(boardHeight(listOf(short), 5), boardHeight(listOf(short), 9))
        assertTrue(boardHeight(listOf(short), 5) > boardHeight(listOf(short), 4))
    }
}
