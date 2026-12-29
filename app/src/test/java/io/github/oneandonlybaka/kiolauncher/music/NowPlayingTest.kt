// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import org.junit.Assert.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingTest {
    @Test
    fun titleOnlyWhilePlaying() {
        assertEquals("Band – Song", NowPlaying.format("playing", "Band", "Song"))
        assertEquals("Radio One", NowPlaying.format("playing", "", "Radio One"))
        assertEquals("Song", NowPlaying.format("playing", "[unknown]", "Song"))
        assertNull(NowPlaying.format("paused", "Band", "Song"))
        assertNull(NowPlaying.format("playing", "Band", " "))
        assertEquals(60, NowPlaying.format("playing", "A", "x".repeat(200))!!.length)
    }

    @Test
    fun readsListAndTextForm() {
        assertEquals(listOf("playing", "", "Song | live"), NowPlaying.parse(Json.parseToJsonElement("""["playing", null, "Song | live"]""")))
        assertEquals(listOf("idle", "", ""), NowPlaying.parse(JsonPrimitive("""["idle", null, null]""")))
        assertNull(NowPlaying.parse(JsonPrimitive("unavailable")))
    }

    @Test
    fun aLineCutShortEndsWithAWholeSign() {
        // A musical note takes two places in the text; cut in its middle, half a sign would be left.
        val line = NowPlaying.format("playing", "", "x".repeat(58) + "\uD83C\uDFB5\uD83C\uDFB5\uD83C\uDFB5")!!
        assertEquals("x".repeat(58) + "…", line)
        val fits = NowPlaying.format("playing", "", "x".repeat(58) + "\uD83C\uDFB5")!!
        assertEquals("x".repeat(58) + "\uD83C\uDFB5", fits)
        for (title in listOf("\uD83C\uDFB5".repeat(100), "a" + "\uD83C\uDFB5".repeat(100))) {
            val cut = NowPlaying.format("playing", "Band", title)!!
            assertTrue(cut.length <= 60)
            assertTrue(cut.none { it.isHighSurrogate() } || cut.zipWithNext().all { (a, b) -> !a.isHighSurrogate() || b.isLowSurrogate() })
        }
    }

    @Test
    fun onlyAPlayerThatPlaysHasALine() {
        for (state in listOf("", "Playing", "PLAYING", " playing", "buffering", "idle", "off", "unavailable", "unknown", "None")) {
            assertNull(state, NowPlaying.format(state, "Band", "Song"))
        }
        assertNull(NowPlaying.format("playing", "Band", ""))
        assertNull(NowPlaying.format("playing", "Band", "\n\t "))
        assertEquals("Band – Song", NowPlaying.format("playing", "  Band ", "\tSong\n"))
        assertEquals("Song", NowPlaying.format("playing", " [Unknown Artist] ", "Song"))
        assertEquals("", NowPlaying.knownArtist("["))
        assertEquals("AC/DC [live]", NowPlaying.knownArtist("AC/DC [live]"))
    }

    @Test
    fun whatIsNoListOfThreeIsNothingToShow() {
        for (text in listOf("[]", """["playing"]""", """["playing","a","b","c"]""", "{}", "null", "3", "\"\"", """{"0":"playing"}""")) {
            assertNull(text, NowPlaying.parse(Json.parseToJsonElement(text)))
        }
        for (text in listOf("", "[", "playing", "[\"playing\",", "None")) assertNull(text, NowPlaying.parse(JsonPrimitive(text)))
        // What is no text in the list becomes one, or an empty one: the size is what counts.
        assertEquals(listOf("playing", "7", ""), NowPlaying.parse(Json.parseToJsonElement("""["playing", 7, ["Song"]]""")))
    }
}
