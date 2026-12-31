// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import org.junit.Assert.assertTrue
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

    @Test
    fun aPlayerOfHomeAssistantWithOddFacts() {
        fun parse(text: String) = HomePlayback.parse(Json.parseToJsonElement(text))
        for (text in listOf("[]", """["playing"]""", """["playing","a","b","c"]""", """["playing","a","b","c",1,2]""", "{}", "null", """["off","a","b","c",1]""", """["PLAYING","a","b","c",1]""", """[null,null,null,null,null]""")) {
            assertNull(text, parse(text))
        }
        // No name, no title, features that are no number: it plays, and nothing can be pressed.
        val bare = parse("""["buffering",null,null,null,"many"]""")!!
        assertEquals(Playback(HomePlayback.ID, "", "", "", true, emptySet()), bare)
        assertEquals(emptySet<PlaybackCommand>(), parse("""["playing","a","b","c",null]""")!!.commands)
        assertEquals(emptySet<PlaybackCommand>(), parse("""["playing","a","b","c",99999999999]""")!!.commands)
        assertEquals(emptySet<PlaybackCommand>(), parse("""["playing","a","b","c",1.5]""")!!.commands)
        assertEquals(PlaybackCommand.entries.toSet(), parse("""["playing","a","b","c",-1]""")!!.commands)
        val long = parse("""["paused","${"t".repeat(500)}","${"a".repeat(500)}","${"n".repeat(500)}\u202E\n",0]""")!!
        assertEquals(listOf(120, 120, 120), listOf(long.title.length, long.artist.length, long.source.length))
    }

    @Test
    fun textsOfOthersFitOneLine() {
        assertEquals("", Playback.clean(""))
        assertEquals("", Playback.clean("\u0000\n\r\t\u2028\u2029\u202A\u202E\u2066\u2069"))
        assertEquals("a b", Playback.clean("a\r\n\r\nb"))
        assertEquals("a b", Playback.clean("\u202Ea\u2066\u2069b\u202C"))
        // Cut between the two halves of a sign, the first half goes too.
        assertEquals("x".repeat(119), Playback.clean("x".repeat(119) + "\uD83C\uDFB5" + "y".repeat(50)))
        assertEquals("\uD83C\uDFB5".repeat(60), Playback.clean("\uD83C\uDFB5".repeat(61)))
        val text = StringBuilder("changes")
        assertEquals("changes", Playback.clean(text))
    }

    @Test
    fun amongNoneOrManyOneIsChosen() {
        assertNull(Playback.choose(emptyList(), shown = null))
        val twins = listOf(item("a", true), item("a", false), item("b", true))
        assertEquals(twins[0], Playback.choose(twins, shown = "a"))
        // The one shown last is gone: the first that plays takes its place.
        assertEquals("a", Playback.choose(listOf(item("a", true), item("b", true)), shown = "gone")?.id)
        assertEquals("b", Playback.choose(listOf(item("a", false), item("b", true), item("c", true)), shown = "a")?.id)
    }

    @Test
    fun whatAnAppCanDoIsReadFromEveryBit() {
        assertEquals(emptySet<PlaybackCommand>(), AppPlayback.commands(0))
        assertEquals(PlaybackCommand.entries.toSet(), AppPlayback.commands(-1L))
        assertEquals(setOf(PlaybackCommand.Play), AppPlayback.commands(PlaybackState.ACTION_PLAY))
        assertEquals(setOf(PlaybackCommand.Pause), AppPlayback.commands(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO))
        assertEquals(setOf(PlaybackCommand.Previous), AppPlayback.commands(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
        for (state in listOf(PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR, -5, 9_999)) assertNull("$state", AppPlayback.isPlaying(state))
        for (state in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_CONNECTING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_REWINDING)) {
            assertEquals("$state", true, AppPlayback.isPlaying(state))
        }
    }

    @Test
    fun theKeptListOfMusicIsReadAsFarAsItIsOne() {
        val items = listOf(io.github.oneandonlybaka.kiolauncher.alarm.AlarmMusic("library://radio/1", "Radio \"One\"\n", "radio"))
        assertEquals(items, MusicJson.decode(MusicJson.encode(items)))
        assertEquals(emptyList<Any>(), MusicJson.decode("[]"))
        assertEquals(emptyList<Any>(), MusicJson.decode("""[1, null, "x", [], {}, {"uri":"a","name":"b"}, {"uri":"a","name":"b","type":"film"}, {"name":"b","type":"radio"}]"""))
        assertEquals("", MusicJson.decode("""[{"uri":"a","type":"playlist"}]""").single().name)
        for (broken in listOf("", "{}", "null", "[", "music")) assertTrue(broken, runCatching { MusicJson.decode(broken) }.isFailure)
    }

    @Test
    fun theLibraryOfMusicAssistantIsBounded() {
        fun library(items: String) = MusicJson.parseLibrary(Json.parseToJsonElement("""{"success":true,"result":{"response":{"items":$items}}}""") as kotlinx.serialization.json.JsonObject, "radio")
        assertEquals(emptyList<Any>(), library("null"))
        assertEquals(emptyList<Any>(), library("{}"))
        assertEquals(emptyList<Any>(), library("""[null, 5, "x", {}, {"name":"No uri"}, {"uri":""}, {"uri":7,"name":"n"}, {"uri":"${"u".repeat(301)}","name":"too long"}]"""))
        val found = library("""[{"uri":"library://radio/1","name":"${"n".repeat(500)}"}, {"uri":"library://radio/2"}, {"uri":"library://radio/3","name":""}, {"uri":"library://radio/4","name":null}]""")
        assertEquals(listOf("library://radio/1", "library://radio/2", "library://radio/3", "library://radio/4"), found.map { it.uri })
        assertTrue(found.all { it.type == "radio" && it.name.isNotEmpty() && it.name.length <= 300 })
        assertEquals(listOf("library://radio/2", "library://radio/3", "library://radio/4"), found.drop(1).map { it.name })
        assertEquals(emptyList<Any>(), MusicJson.parseLibrary(kotlinx.serialization.json.JsonObject(emptyMap()), "radio"))
    }
}
