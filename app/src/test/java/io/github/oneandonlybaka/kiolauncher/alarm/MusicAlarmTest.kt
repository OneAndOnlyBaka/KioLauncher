// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import io.github.oneandonlybaka.kiolauncher.music.MusicJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicAlarmTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun volumeRisesFromAQuarterToFull() {
        assertEquals(0.1, MusicAlarm.level(40, 0.0), 1e-9)
        assertEquals(0.1, MusicAlarm.level(40, 4.9), 1e-9)
        assertEquals(0.25, MusicAlarm.level(40, 30.0), 1e-9)
        assertEquals(0.4, MusicAlarm.level(40, 60.0), 1e-9)
        assertEquals(0.4, MusicAlarm.level(40, 600.0), 1e-9)
        var last = 0.0
        for (second in 0..70) {
            val now = MusicAlarm.level(80, second.toDouble())
            assertTrue(now >= last)
            last = now
        }
    }

    @Test
    fun musicSurvivesTheFile() {
        val alarm = Alarm(id = "a", hour = 6, minute = 30, music = AlarmMusic("library://radio/1", "Radio Eins", "radio"), musicVolume = 55, shuffle = true, insist = true)
        assertEquals(listOf(alarm), AlarmJson.decodeList(AlarmJson.encode(listOf(alarm))))
        val plain = Alarm(id = "b", hour = 7, minute = 0)
        assertEquals(listOf(plain), AlarmJson.decodeList(AlarmJson.encode(listOf(plain))))
    }

    @Test
    fun musicFromHomeAssistant() {
        val base = Alarm(id = "a", hour = 6, minute = 30)
        val set = AlarmJson.merge(base, json("""{"music":{"uri":"library://playlist/6","type":"playlist","name":"Morning"},"music_volume":30,"shuffle":true}"""))
        assertEquals(emptyList<String>(), set.errors)
        assertEquals(AlarmMusic("library://playlist/6", "Morning", "playlist"), set.alarm!!.music)
        assertEquals(30, set.alarm.musicVolume)
        assertTrue(set.alarm.shuffle)

        val cleared = AlarmJson.merge(set.alarm, json("""{"music":null}"""))
        assertEquals(emptyList<String>(), cleared.errors)
        assertNull(cleared.alarm!!.music)

        val wrong = AlarmJson.merge(base, json("""{"music":{"uri":"x","type":"album"},"music_volume":0,"shuffle":"yes"}"""))
        assertEquals(3, wrong.errors.size)
        assertNull(wrong.alarm!!.music)
    }

    @Test
    fun readsTheLibraryAnswer() {
        val answer = json(
            """{"id":2,"type":"result","success":true,"result":{"response":{"items":[
               {"media_type":"radio","uri":"library://radio/1","name":"Kio Testradio","image":null},
               {"media_type":"radio","name":"without address"},
               {"media_type":"radio","uri":"library://radio/2","name":""}]}}}""",
        )
        assertEquals(
            listOf(AlarmMusic("library://radio/1", "Kio Testradio", "radio"), AlarmMusic("library://radio/2", "library://radio/2", "radio")),
            MusicJson.parseLibrary(answer, "radio"),
        )
        val items = MusicJson.parseLibrary(answer, "radio")
        assertEquals(items, MusicJson.decode(MusicJson.encode(items)))
    }
}
