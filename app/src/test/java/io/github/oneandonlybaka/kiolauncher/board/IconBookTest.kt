// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import androidx.compose.ui.graphics.vector.PathParser
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconBookTest {
    /** Made by the build, see the task `MdiIcons`. */
    private val file = File(checkNotNull(System.getProperty("kio.icons")))
    private var reads = 0
    private val book = IconBook { reads++; file.inputStream() }

    @Test
    fun `every icon can be drawn`() {
        val lines = file.readLines()
        assertTrue(lines.size > 7000)
        for (line in lines) {
            val (name, path) = line.split(' ', limit = 2)
            assertTrue(name, name.matches(Regex("[a-z0-9-]+")) && PathParser().parsePathString(path).toNodes().size > 1)
        }
    }

    @Test
    fun `the logos of brands are not among them`() {
        for (name in listOf("android", "apple", "spotify", "google", "microsoft", "github", "home-assistant")) assertNull(name, book.outline("mdi:$name"))
    }

    @Test
    fun `the icons of the tones and those of the documentation are there`() {
        for (name in Tone.entries.mapNotNull { it.icon } + listOf("mdi:washing-machine", "mdi:stove", "mdi:robot-vacuum", "mdi:alarm", "mdi:window-open-variant")) assertNotNull(name, book.outline(name))
    }

    @Test
    fun `a name is looked up once, and only a whole one is found`() {
        val alarm = book.outline("mdi:alarm")
        assertEquals(alarm, book.outline("mdi:alarm"))
        assertEquals(1, reads)
        for (name in listOf("mdi:alar", "alarm", "hue:alarm", "mdi:", "mdi:alarm M12", "mdi:Alarm", "")) assertNull(name, book.outline(name))
    }

    @Test
    fun `without the file there are no icons, but no crash either`() = assertNull(IconBook { throw IOException() }.outline("mdi:alarm"))
}
