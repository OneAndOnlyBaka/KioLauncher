// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY
import java.time.LocalDate

class AlarmJsonTest {
    private val base = Alarm("a", "Work", 6, 30, days = setOf(MONDAY, TUESDAY))
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject
    private fun merged(fields: String, onto: Alarm? = base) = AlarmJson.merge(onto, json("""{"id":"a",$fields}"""))

    /** The one thing that was wrong with [fields], which must have left the alarm as it was. */
    private fun refused(fields: String): String {
        val result = merged(fields)
        assertEquals(fields, base, result.alarm)
        assertEquals(fields, 1, result.errors.size)
        return result.errors.single()
    }

    @Test
    fun `ids are short and plain, as they become part of topics`() {
        assertTrue(Alarm.isValidId("weekdays_2"))
        assertTrue(Alarm.isValidId("a".repeat(24)))
        for (bad in listOf("", "a".repeat(25), "Work", "a b", "a/b", "a-b", "a.b", "a+", "a#", "früh", "a\n", "будильник")) {
            assertFalse(bad, Alarm.isValidId(bad))
            assertNull(bad, AlarmJson.merge(null, json("""{"id":${Json.encodeToString(kotlinx.serialization.serializer<String>(), bad)},"time":"06:30"}""")).alarm)
        }
    }

    @Test
    fun `without an id that is a text there is no new alarm`() {
        for (id in listOf("5", "null", "true", "[\"a\"]", "{}")) {
            val result = AlarmJson.merge(null, json("""{"id":$id,"time":"06:30"}"""))
            assertNull(id, result.alarm)
            assertEquals(id, 1, result.errors.size)
        }
        assertNull(AlarmJson.merge(null, json("""{"time":"06:30"}""")).alarm)
        assertNull(AlarmJson.merge(null, json("{}")).alarm)
    }

    @Test
    fun `an alarm that exists is changed without naming its id again`() {
        assertEquals(base.copy(name = "Late"), AlarmJson.merge(base, json("""{"name":"Late"}""")).alarm)
        assertEquals(base, AlarmJson.merge(base, json("{}")).alarm)
    }

    @Test
    fun `a new alarm has the defaults for everything but its time`() {
        val result = merged(""""time":"07:05"""", onto = null)
        assertEquals(Alarm("a", hour = 7, minute = 5), result.alarm)
        assertEquals(emptyList<String>(), result.errors)
    }

    @Test
    fun `the time is hours and minutes, with seconds that do not count`() {
        assertEquals(base.copy(hour = 0, minute = 0), merged(""""time":"00:00"""").alarm)
        assertEquals(base.copy(hour = 23, minute = 59), merged(""""time":"23:59"""").alarm)
        assertEquals(base.copy(hour = 7, minute = 5), merged(""""time":"07:05:59"""").alarm)
        assertEquals(base.copy(hour = 7, minute = 5), merged(""""time":"07:05:59.123456"""").alarm)
    }

    @Test
    fun `what is no time leaves the time as it was and makes no new alarm`() {
        val bad = listOf(
            "\"24:00\"", "\"7:05\"", "\"07:5\"", "\"0705\"", "\"07.05\"", "\"07:60\"", "\"-1:00\"", "\"\"", "\" 07:05\"", "\"07:05 \"",
            "\"7 am\"", "\"07:05:99\"", "\"07:05Z\"", "\"T07:05\"", "\"٠٧:٠٥\"", "705", "7.05", "null", "true", "[7,5]", "{\"hour\":7}",
        )
        for (time in bad) {
            assertEquals(time, "time: expected HH:MM", refused("\"time\":$time"))
            val created = merged("\"time\":$time", onto = null)
            assertNull(time, created.alarm)
            assertEquals(time, listOf("time: expected HH:MM"), created.errors)
        }
    }

    @Test
    fun `days are named by their first three letters in any case`() {
        assertEquals(DayOfWeek.entries.toSet(), merged(""""days":["mon","TUE","Wednesday","thu","fri","SATURDAY","sun"]""").alarm?.days)
        assertEquals(setOf(SUNDAY), merged(""""days":["sun","Sun","sunday"]""").alarm?.days)
        assertEquals(emptySet<DayOfWeek>(), merged(""""days":[]""").alarm?.days)
        // Only the three letters are looked at, so a German Monday is one too.
        assertEquals(setOf(MONDAY), merged(""""days":["Montag"]""").alarm?.days)
    }

    @Test
    fun `one day that is none refuses the whole list`() {
        val bad = listOf(
            "[\"mon\",\"xyz\"]", "[\"mo\"]", "[\"\"]", "[1]", "[null]", "[[\"mon\"]]", "[{\"day\":\"mon\"}]", "[\"lun\"]",
            "\"mon\"", "\"mon,tue\"", "null", "1", "true", "{\"mon\":true}",
        )
        for (days in bad) assertEquals(days, "days: expected a list of mon, tue, wed, thu, fri, sat, sun", refused("\"days\":$days"))
    }

    @Test
    fun `a name is trimmed and cut, and may be in any script`() {
        assertEquals("Work", merged(""""name":"  Work \n"""").alarm?.name)
        assertEquals("n".repeat(Alarm.MAX_NAME), merged(""""name":"${"n".repeat(500)}"""").alarm?.name)
        assertEquals("Früh 早 🌅 \"x\"", merged(""""name":"Früh 早 🌅 \"x\""""").alarm?.name)
        assertEquals("", merged(""""name":""""").alarm?.name)
        for (bad in listOf("5", "null", "true", "[\"x\"]", "{}")) assertEquals(bad, "name: expected text", refused("\"name\":$bad"))
    }

    @Test
    fun `switches take true and false only`() {
        assertEquals(false, merged(""""enabled":false""").alarm?.enabled)
        assertEquals(true, merged(""""shuffle":true""").alarm?.shuffle)
        assertEquals(true, merged(""""insist":true""").alarm?.insist)
        for (key in listOf("enabled", "shuffle", "insist")) {
            for (bad in listOf("1", "0", "null", "\"on\"", "\"yes\"", "[true]", "{}")) {
                assertEquals("$key $bad", "$key: expected true or false", refused("\"$key\":$bad"))
            }
        }
        // Text is no switch for what makes an alarm louder or harder to stop.
        assertEquals("insist: expected true or false", refused(""""insist":"true""""))
        assertEquals("shuffle: expected true or false", refused(""""shuffle":"true""""))
    }

    @Test
    fun `switching on and off and deleting take the words true and false as text too, shuffle and insist do not`() {
        // Automations send them this way; what is taken must not change under them.
        assertEquals(false, merged(""""enabled":"false"""").alarm?.enabled)
        assertEquals(true, merged(""""enabled":"true"""", onto = base.copy(enabled = false)).alarm?.enabled)
        assertEquals(emptyList<String>(), merged(""""enabled":"true"""").errors)
        assertTrue(AlarmJson.deletes(json("""{"id":"a","delete":true}""")))
        assertTrue(AlarmJson.deletes(json("""{"id":"a","delete":"true"}""")))
        // In any case, as the parser reads the words.
        assertTrue(AlarmJson.deletes(json("""{"id":"a","delete":"TRUE"}""")))
        assertEquals(false, merged(""""enabled":"False"""").alarm?.enabled)
        for (no in listOf("false", "\"false\"", "1", "\"1\"", "\"yes\"", "\"\"", "null", "[true]", "{}")) {
            assertFalse(no, AlarmJson.deletes(json("""{"id":"a","delete":$no}""")))
        }
        assertFalse(AlarmJson.deletes(json("""{"id":"a"}""")))
        // In a message that changes the alarm the field is passed over, whatever it holds.
        assertEquals(emptyList<String>(), merged(""""delete":false,"name":"Kept"""").errors)
        // What makes an alarm louder or harder to stop takes no text, in whatever case.
        for (key in listOf("shuffle", "insist")) {
            for (text in listOf("true", "false", "TRUE")) assertEquals("$key $text", "$key: expected true or false", refused("\"$key\":\"$text\""))
        }
    }

    @Test
    fun `snooze and volume stay within their limits`() {
        assertEquals(1, merged(""""snooze_minutes":1""").alarm?.snoozeMinutes)
        assertEquals(Alarm.MAX_SNOOZE, merged(""""snooze_minutes":60""").alarm?.snoozeMinutes)
        for (bad in listOf("0", "-1", "61", "1.5", "99999999999999999999", "null", "true", "\"\"", "\"nine\"", "[5]")) {
            assertEquals(bad, "snooze_minutes: expected 1-60", refused("\"snooze_minutes\":$bad"))
        }
        assertEquals(Alarm.MIN_MUSIC_VOLUME, merged(""""music_volume":5""").alarm?.musicVolume)
        assertEquals(100, merged(""""music_volume":100""").alarm?.musicVolume)
        for (bad in listOf("4", "0", "-50", "101", "50.5", "null", "\"loud\"")) {
            assertEquals(bad, "music_volume: expected 5-100", refused("\"music_volume\":$bad"))
        }
    }

    @Test
    fun `a date is a day of the calendar between 2000 and 2199`() {
        assertEquals(LocalDate.of(2028, 2, 29), merged(""""date":"2028-02-29"""").alarm?.date)
        assertEquals(LocalDate.of(2000, 1, 1), merged(""""skip":"2000-01-01"""").alarm?.skip)
        assertEquals(LocalDate.of(2199, 12, 31), merged(""""date":"2199-12-31"""").alarm?.date)
        val bad = listOf(
            "\"2027-02-29\"", "\"2027-13-01\"", "\"2027-00-10\"", "\"2027-04-31\"", "\"1999-12-31\"", "\"2200-01-01\"", "\"-2027-01-01\"",
            "\"27-01-01\"", "\"2027-1-1\"", "\"01.01.2027\"", "\"2027/01/01\"", "\"2027-01-01T06:30\"", "\"tomorrow\"", "\" 2027-01-01\"",
            "20270101", "true", "[\"2027-01-01\"]", "{}",
        )
        for (date in bad) {
            assertEquals(date, "date: expected YYYY-MM-DD", refused("\"date\":$date"))
            assertEquals(date, "skip: expected YYYY-MM-DD", refused("\"skip\":$date"))
        }
    }

    @Test
    fun `an empty date takes the date away`() {
        val dated = base.copy(date = LocalDate.of(2027, 1, 1), skip = LocalDate.of(2027, 1, 4))
        for (none in listOf("\"\"", "null", "\"null\"")) {
            val result = AlarmJson.merge(dated, json("""{"id":"a","date":$none,"skip":$none}"""))
            assertNull(none, result.alarm?.date)
            assertNull(none, result.alarm?.skip)
            assertEquals(none, emptyList<String>(), result.errors)
        }
    }

    @Test
    fun `a pause is one stretch of days and nothing else`() {
        assertEquals(AlarmPause(LocalDate.of(2028, 2, 29), LocalDate.of(2028, 2, 29)), merged(""""pause":{"from":"2028-02-29","until":"2028-02-29"}""").alarm?.pause)
        assertEquals(AlarmPause(null, LocalDate.of(2027, 1, 9)), merged(""""pause":{"from":null,"until":"2027-01-09"}""").alarm?.pause)
        val paused = base.copy(pause = AlarmPause(null, LocalDate.of(2027, 1, 9)))
        assertNull(AlarmJson.merge(paused, json("""{"pause":""}""")).alarm?.pause)
        val bad = listOf(
            "{}", "[]", "[\"2027-01-01\",\"2027-01-09\"]", "false", "0", "\"until 2027-01-09\"", "{\"until\":null}", "{\"until\":20270109}",
            "{\"until\":\"2027-02-29\"}", "{\"from\":\"\",\"until\":\"2027-01-09\"}", "{\"from\":\"2027-01-10\",\"until\":\"2027-01-09\"}",
            "{\"until\":\"2027-01-09\",\"alarms\":[\"a\"]}", "{\"until\":\"2027-01-09\",\"UNTIL\":\"2027-01-09\"}",
        )
        for (pause in bad) assertTrue(pause, refused("\"pause\":$pause").startsWith("pause: expected"))
    }

    @Test
    fun `music is a station or a playlist with an address`() {
        val radio = merged(""""music":{"uri":" library://radio/1 ","type":"radio","name":" Morning "}""").alarm?.music
        assertEquals(AlarmMusic("library://radio/1", "Morning", AlarmMusic.RADIO), radio)
        assertEquals("library://playlist/7", merged(""""music":{"uri":"library://playlist/7","type":"playlist"}""").alarm?.music?.name)
        assertEquals("library://playlist/7", merged(""""music":{"uri":"library://playlist/7","type":"playlist","name":"  "}""").alarm?.music?.name)
        assertEquals("library://playlist/7", merged(""""music":{"uri":"library://playlist/7","type":"playlist","name":7}""").alarm?.music?.name)
        val longName = merged(""""music":{"uri":"x","type":"radio","name":"${"n".repeat(500)}"}""").alarm?.music?.name
        assertEquals(AlarmMusic.MAX_NAME, longName?.length)
        assertNotNull(merged(""""music":{"uri":"${"u".repeat(AlarmMusic.MAX_URI)}","type":"radio"}""").alarm?.music)
        val bad = listOf(
            "{}", "[]", "true", "5", "\"library://radio/1\"", "{\"uri\":\"x\"}", "{\"type\":\"radio\"}", "{\"uri\":\"\",\"type\":\"radio\"}",
            "{\"uri\":\"   \",\"type\":\"radio\"}", "{\"uri\":5,\"type\":\"radio\"}", "{\"uri\":\"x\",\"type\":\"album\"}",
            "{\"uri\":\"x\",\"type\":\"Radio\"}", "{\"uri\":\"x\",\"type\":null}", "{\"uri\":\"${"u".repeat(AlarmMusic.MAX_URI + 1)}\",\"type\":\"radio\"}",
        )
        for (music in bad) assertTrue(music, refused("\"music\":$music").startsWith("music: expected"))
    }

    @Test
    fun `no music takes the music away and leaves the tone`() {
        val withMusic = base.copy(music = AlarmMusic("x", "X", AlarmMusic.RADIO), tone = "content://media/internal/audio/media/7")
        for (none in listOf("null", "\"\"")) {
            val result = AlarmJson.merge(withMusic, json("""{"music":$none}"""))
            assertEquals(none, withMusic.copy(music = null), result.alarm)
            assertEquals(none, emptyList<String>(), result.errors)
        }
    }

    @Test
    fun `what is right in a message is taken although something else in it is wrong`() {
        val result = merged(""""name":"New","days":["mon","nope"],"snooze_minutes":3,"time":"99:99","colour":"red","insist":"yes"""")
        assertEquals(base.copy(name = "New", snoozeMinutes = 3), result.alarm)
        assertEquals(4, result.errors.size)
    }

    @Test
    fun `a field that is not known is named, cut short`() {
        assertEquals("colour: unknown", refused(""""colour":"red""""))
        assertEquals("${"k".repeat(24)}: unknown", refused(""""${"k".repeat(5000)}":1"""))
        // The command itself and what the alarm centre deals with are not unknown.
        assertEquals(emptyList<String>(), merged(""""delete":false""").errors)
    }

    @Test
    fun `everything an alarm has survives the file`() {
        val full = Alarm(
            id = "full_1", name = "Früh \"auf\" 早\n", hour = 23, minute = 59, enabled = false, days = setOf(SUNDAY, MONDAY),
            date = LocalDate.of(2028, 2, 29), skip = LocalDate.of(2027, 1, 3), pause = AlarmPause(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)),
            tone = "content://media/internal/audio/media/12?title=A&b", snoozeMinutes = 60,
            music = AlarmMusic("library://radio/1", "Radio \"One\"", AlarmMusic.RADIO), musicVolume = 5, shuffle = true, insist = true,
        )
        // Names are trimmed when they are read, as they are when they are set.
        val expected = full.copy(name = full.name.trim())
        assertEquals(listOf(expected, base), AlarmJson.decodeList(AlarmJson.encode(listOf(full, base))))
        assertEquals(emptyList<Alarm>(), AlarmJson.decodeList(AlarmJson.encode(emptyList())))
    }

    @Test
    fun `an alarm is written the way Home Assistant may send it back`() {
        val encoded = AlarmJson.encode(base.copy(hour = 6, minute = 5))
        assertEquals("\"06:05\"", encoded["time"].toString())
        assertEquals("""["mon","tue"]""", encoded["days"].toString())
        assertFalse("date" in encoded || "skip" in encoded || "pause" in encoded || "music" in encoded)
        val again = AlarmJson.merge(null, encoded)
        assertEquals(base.copy(minute = 5), again.alarm)
        assertEquals(emptyList<String>(), again.errors)
    }

    @Test
    fun `a file that is damaged gives the alarms that can still be read`() {
        for (broken in listOf("", " ", "{}", "null", "[", "\"x\"", "5", "{\"alarms\":[]}")) {
            assertEquals(broken, emptyList<Alarm>(), AlarmJson.decodeList(broken))
        }
        val mixed = """[5, null, "x", [], {}, {"id":"no_time"}, {"time":"06:30"}, {"id":"Bad Id","time":"06:30"},
            {"id":"bad_time","time":"6:30"}, {"id":"good","time":"06:30","days":"all","snooze_minutes":0,"extra":1}]"""
        assertEquals(listOf(Alarm("good", hour = 6, minute = 30)), AlarmJson.decodeList(mixed))
    }

    @Test
    fun `a long list is read to its end`() {
        val many = (1..2000).map { Alarm("a$it", hour = it % 24, minute = it % 60) }
        assertEquals(many, AlarmJson.decodeList(AlarmJson.encode(many)))
    }
}
