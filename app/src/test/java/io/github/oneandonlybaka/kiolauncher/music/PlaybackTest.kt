// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.media.session.PlaybackState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackTest {
    private fun item(id: String, playing: Boolean) = Playback(id, "Title", "", "App", playing, emptySet())

    @Test
    fun whatPlaysComesBeforeWhatIsPaused() {
        assertNull(Playback.choose(emptyList(), shown = "a"))
        assertEquals("b", Playback.choose(listOf(item("a", false), item("b", true)), shown = "a")?.id)
        assertEquals("a", Playback.choose(listOf(item("a", false), item("b", false)), shown = null)?.id)
    }

    @Test
    fun pausingKeepsTheSameOne() {
        assertEquals("b", Playback.choose(listOf(item("a", false), item("b", false)), shown = "b")?.id)
        assertEquals("b", Playback.choose(listOf(item("a", true), item("b", true)), shown = "b")?.id)
    }

    @Test
    fun readsThePlayerOfHomeAssistant() {
        val playing = HomePlayback.parse(Json.parseToJsonElement("""["playing","Song","[unknown]","Kitchen",16433]"""))!!
        assertEquals("Song", playing.title)
        assertEquals("", playing.artist)
        assertEquals("Kitchen", playing.source)
        assertEquals(PlaybackCommand.entries.toSet(), playing.commands)
        val radio = HomePlayback.parse(JsonPrimitive("""["paused",null,null,"Kitchen",16385]"""))!!
        assertEquals("Kitchen", radio.title)
        assertEquals(false, radio.playing)
        assertEquals(setOf(PlaybackCommand.Play, PlaybackCommand.Pause), radio.commands)
        assertNull(HomePlayback.parse(Json.parseToJsonElement("""["idle","Song",null,"Kitchen",0]""")))
        assertNull(HomePlayback.parse(JsonPrimitive("unavailable")))
    }

    @Test
    fun boundsWhatOthersWrite() {
        assertEquals("One Two", Playback.clean(" One\n\u202ETwo\u0000 "))
        assertEquals(120, Playback.clean("x".repeat(500_000)).length)
        assertEquals("x".repeat(119), Playback.clean("x".repeat(119) + "\uD83C\uDFB5"))
    }

    @Test
    fun readsStateAndActionsOfAnApp() {
        assertEquals(true, AppPlayback.isPlaying(PlaybackState.STATE_BUFFERING))
        assertEquals(false, AppPlayback.isPlaying(PlaybackState.STATE_PAUSED))
        assertNull(AppPlayback.isPlaying(PlaybackState.STATE_STOPPED))
        assertEquals(setOf(PlaybackCommand.Play, PlaybackCommand.Pause), AppPlayback.commands(PlaybackState.ACTION_PLAY_PAUSE))
        assertEquals(setOf(PlaybackCommand.Next), AppPlayback.commands(PlaybackState.ACTION_SKIP_TO_NEXT))
    }
}
