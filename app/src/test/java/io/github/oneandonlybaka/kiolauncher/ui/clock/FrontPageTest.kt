// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import org.junit.Assert.assertEquals
import org.junit.Test

class FrontPageTest {
    private val troubles = listOf("No network", "Photo unreadable: a.jpg")

    @Test
    fun aMessageMakesTheHeadline() {
        val page = FrontPage.of("Laundry", "The machine is done.", troubles, listOf(BoardLine("Alarm 6:30")))
        assertEquals(FrontPage("Laundry", "The machine is done.", troubles, listOf(BoardLine("Alarm 6:30"))), page)
        assertEquals("The machine is done.", FrontPage.of(" ", "The machine is done.", emptyList(), emptyList()).headline)
    }

    @Test
    fun otherwiseTheMostImportantTroubleDoes() {
        assertEquals(FrontPage("No network", null, listOf("Photo unreadable: a.jpg"), emptyList()), FrontPage.of(null, null, troubles, emptyList()))
        assertEquals(FrontPage(null, null, emptyList(), emptyList()), FrontPage.of("", null, emptyList(), emptyList()))
    }

    @Test
    fun `a message of a title or of a text alone is the headline without a story`() {
        assertEquals(FrontPage("Laundry", null, troubles, emptyList()), FrontPage.of("  Laundry ", null, troubles, emptyList()))
        assertEquals(FrontPage("Done.", null, troubles, emptyList()), FrontPage.of(null, "Done.", troubles, emptyList()))
        assertEquals(FrontPage("Done.", null, troubles, emptyList()), FrontPage.of("\n\t", " Done. ", troubles, emptyList()))
    }

    @Test
    fun `a message of blanks is none, and no trouble is reported twice`() {
        val page = FrontPage.of(" ", "\n", troubles, listOf(BoardLine("Timer 5:00")))
        assertEquals(FrontPage("No network", null, listOf("Photo unreadable: a.jpg"), listOf(BoardLine("Timer 5:00"))), page)
        assertEquals(FrontPage("No network", null, emptyList(), emptyList()), FrontPage.of(null, null, listOf("No network"), emptyList()))
    }
}
