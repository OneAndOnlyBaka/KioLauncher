// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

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
}
