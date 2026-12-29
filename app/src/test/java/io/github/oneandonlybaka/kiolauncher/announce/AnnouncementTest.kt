// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.announce

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun theTokenGoesAlongOnlyForHomeAssistantsSounds() {
        assertTrue(Announcement.tokenAllowed("/media/local/gong.mp3"))
        assertTrue(Announcement.tokenAllowed("/local/gong.mp3"))
        assertTrue(Announcement.tokenAllowed("/api/tts_proxy/abc.mp3"))
        assertFalse(Announcement.tokenAllowed("/api/services/lock/unlock"))
        assertFalse(Announcement.tokenAllowed("/api/history/period"))
        assertFalse(Announcement.tokenAllowed("/media/../api/states"))
        assertFalse(Announcement.tokenAllowed("/media/%2e%2e/api/states"))
        assertFalse(Announcement.tokenAllowed("/media/%2E%2E%2Fapi/states"))
        assertFalse(Announcement.tokenAllowed("/media\\..\\api"))
        assertFalse(Announcement.tokenAllowed("https://example.org/media/a.mp3"))
    }

    @Test
    fun rejectsOverlongNames() {
        assertNull(Announcement.parse("""{"message":"Hello","language":"${"d".repeat(101)}"}"""))
        assertNull(Announcement.parse("""{"message":"Hello","engine":"${"t".repeat(101)}"}"""))
    }
}
