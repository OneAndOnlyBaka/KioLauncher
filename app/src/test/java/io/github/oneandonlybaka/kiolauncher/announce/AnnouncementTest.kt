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
    fun whoeverGivesAnIdIsToldWhatBecameOfIt() {
        val asked = Announcement.parse("""{"message":"Dinner","id":"a1-b_2"}""")!!
        assertEquals("a1-b_2", asked.id)
        assertEquals("""{"id":"a1-b_2","heard":true}""", asked.result(""))
        assertEquals("""{"id":"a1-b_2","heard":false,"problem":"stopped"}""", asked.result("stopped"))
        for (id in listOf("\"a b\"", "\"${"a".repeat(65)}\"", "7", "null")) assertNull(id, Announcement.parse("""{"message":"Dinner","id":$id}"""))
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

    @Test
    fun `a sentence is cut to a length that can be spoken`() {
        assertEquals(1000, Announcement.parse("x".repeat(5000))?.message?.length)
        assertEquals(1000, Announcement.parse("""{"message":"${"x".repeat(5000)}"}""")?.message?.length)
        assertEquals("Привет 你好 🔔", Announcement.parse("""{"message":" Привет 你好 🔔 "}""")?.message)
    }

    @Test
    fun `fields of the wrong kind count as missing`() {
        assertEquals(Announcement(message = "Hello"), Announcement.parse("""{"message":"Hello","url":5,"volume":"loud","language":7,"engine":null,"wake":"yes","stop":0,"colour":"red"}"""))
        assertEquals(Announcement(message = "Hello", volume = 0), Announcement.parse("""{"message":"Hello","volume":-20}"""))
        assertEquals(Announcement(message = "Hello"), Announcement.parse("""{"message":"Hello","volume":50.5}"""))
        assertNull(Announcement.parse("""{"message":5}"""))
        assertNull(Announcement.parse("""{"message":"  ","url":""}"""))
        assertNull(Announcement.parse("""{"stop":false}"""))
        assertNull(Announcement.parse("{}"))
        assertNull(Announcement.parse("""{"message":"Hello"} and more"""))
    }

    @Test
    fun `stopping may come with something new to say`() {
        assertEquals(Announcement(message = "Never mind", stop = true), Announcement.parse("""{"stop":true,"message":"Never mind"}"""))
    }

    @Test
    fun `a sound is an address of the web or a path, and nothing else`() {
        for (url in listOf("http://example.org/a.mp3", "https://example.org:8443/a.mp3?x=1&y=2#t", "/local/ding.mp3", "/media/local/a%20b.mp3")) {
            assertEquals(url, url, Announcement.parse("""{"url":"$url"}""")?.url)
        }
        val bad = listOf(
            "ftp://example.org/a.mp3", "content://media/internal/audio/media/7", "javascript:alert(1)", "data:audio/mp3;base64,AAAA", "example.org/a.mp3",
            "local/ding.mp3", "//example.org/a.mp3", "HTTP://example.org/a.mp3", "http:/example.org", "/a\\tb.mp3", "/a\\u0000b.mp3", "/a\\u00a0b.mp3",
            "http://example.org/a b.mp3", "/" + "a".repeat(1000),
        )
        for (url in bad) assertNull(url, Announcement.parse("""{"url":"$url"}"""))
        assertNull(Announcement.parse("""{"message":"Still not said","url":"ftp://example.org/a.mp3"}"""))
    }

    @Test
    fun `a path keeps to the server it is resolved against`() {
        assertEquals("http://ha.example:8123/local/a.mp3", Announcement.resolve("http://ha.example:8123///", "/local/a.mp3"))
        assertEquals("http://ha.example:8123/@other.example/a.mp3", Announcement.resolve("http://ha.example:8123", "/@other.example/a.mp3"))
        assertEquals("http://other.example/a.mp3", Announcement.resolve("http://ha.example:8123", "http://other.example/a.mp3"))
    }

    @Test
    fun `the token goes along for no path that only resembles a folder of sounds`() {
        for (path in listOf("/local", "/localx/a.mp3", "/LOCAL/a.mp3", "/Media/a.mp3", "/api/tts_proxy", "/api/tts_proxyx/a", "/api/", "/", "",
            "/local/..", "/local/a/../../api/states", "/local/%2E%2E/api", "/local/%5c..%5capi", "/local/a%2Fb", "http://ha.example/local/a.mp3", "/x/local/a.mp3")) {
            assertFalse(path, Announcement.tokenAllowed(path))
        }
        assertTrue(Announcement.tokenAllowed("/local/a.b/c-d_e.mp3?v=2"))
    }
}
