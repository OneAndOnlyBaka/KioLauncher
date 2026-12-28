// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Test

class FrontPageTest {
    private val troubles = listOf("No network", "Photo unreadable: a.jpg")

    @Test
    fun aMessageMakesTheHeadline() {
        val page = FrontPage.of("Laundry", "The machine is done.", troubles, listOf("Alarm 6:30"))
        assertEquals(FrontPage("Laundry", "The machine is done.", troubles, listOf("Alarm 6:30")), page)
        assertEquals("The machine is done.", FrontPage.of(" ", "The machine is done.", emptyList(), emptyList()).headline)
    }

    @Test
    fun otherwiseTheMostImportantTroubleDoes() {
        assertEquals(FrontPage("No network", null, listOf("Photo unreadable: a.jpg"), emptyList()), FrontPage.of(null, null, troubles, emptyList()))
        assertEquals(FrontPage(null, null, emptyList(), emptyList()), FrontPage.of("", null, emptyList(), emptyList()))
    }
}
