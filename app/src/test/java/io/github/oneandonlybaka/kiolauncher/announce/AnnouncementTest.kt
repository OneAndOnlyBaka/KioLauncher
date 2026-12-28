// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.announce

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnnouncementTest {
    @Test
    fun plainTextIsASentence() {
        assertEquals(Announcement(message = "The doorbell rang"), Announcement.parse(" The doorbell rang\n"))
        assertNull(Announcement.parse("  "))
    }

    @Test
    fun json() {
        assertEquals(
            Announcement(message = "Dinner is ready", url = "/local/gong.mp3", volume = 60, language = "de", engine = "tts.piper", wake = true),
            Announcement.parse(
                """{"message":"Dinner is ready","url":"/local/gong.mp3","volume":60,"language":"de","engine":"tts.piper","wake":true}""",
            ),
        )
        assertEquals(Announcement(url = "https://example.org/a.mp3", volume = 100), Announcement.parse("""{"url":"https://example.org/a.mp3","volume":250}"""))
        assertEquals(Announcement(stop = true), Announcement.parse("""{"stop":true}"""))
    }

    @Test
    fun rejectsWhatCannotBePlayed() {
        assertNull(Announcement.parse("""{"volume":50}"""))
        assertNull(Announcement.parse("""{"url":"file:///sdcard/x.mp3"}"""))
        assertNull(Announcement.parse("""{"url":"//example.org/x.mp3"}"""))
        assertNull(Announcement.parse("""{"url":"/a b.mp3"}"""))
        assertNull(Announcement.parse("{broken"))
    }

    @Test
    fun pathsComeFromHomeAssistant() {
        assertEquals("http://ha.local:8123/local/ding.mp3", Announcement.resolve("http://ha.local:8123/", "/local/ding.mp3"))
        assertEquals("https://example.org/a.mp3", Announcement.resolve("http://ha.local:8123", "https://example.org/a.mp3"))
    }
}
