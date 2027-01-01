// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The alarm clock as a whole, with a clock that is moved by hand and Android's wake-up played by the test. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlarmCenterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val berlin = ZoneId.of("Europe/Berlin")
    private val scope = TestScope()
    private val events = mutableListOf<String>()
    private var rung = 0

    /** What Android was last asked to wake the tablet for. */
    private var wakeAt: Long? = null

    /** Added to the time that passes in [scope]. */
    private var offset = at("2027-06-01T05:00")
    private fun now() = offset + scope.currentTime
    private val file get() = File(folder.root, "alarms.json")

    private fun at(local: String) = LocalDateTime.parse(local).atZone(berlin).toInstant().toEpochMilli()
    private fun time(millis: Long?) = millis?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), berlin).toString() }

    private fun center() = AlarmCenter(
        file, scope,
        { slot, at, asAlarmClock ->
            assertEquals(Wakeups.SLOT_ALARM, slot)
            assertTrue(asAlarmClock)
            wakeAt = at
        },
        { type, alarm, answered ->
            events += "$type ${alarm.id}"
            if (!answered && type != "unanswered") nobody += alarm.id
        }, { rung++ }, ::now, { berlin },
    )

    /** Alarms that ended or come back because nobody answered. */
    private val nobody = mutableListOf<String>()

    private lateinit var center: AlarmCenter

    @Before
    fun setUp() {
        center = center()
    }

    /** The clock goes on to [local], without anything happening in between. */
    private fun clockTo(local: String) {
        offset = at(local) - scope.currentTime
    }

    /** Goes on to where Android wakes the tablet, and does what it does then. */
    private fun wake() {
        val moment = wakeAt!!
        scope.advanceTimeBy((moment - now()).coerceAtLeast(0))
        center.check()
        scope.runCurrent()
    }

    private fun minutes(count: Int) {
        scope.advanceTimeBy(count * 60_000L)
        scope.runCurrent()
    }

    private fun alarm(id: String, hour: Int, minute: Int, vararg days: DayOfWeek) = Alarm(id = id, hour = hour, minute = minute, days = days.toSet())
    private val daily = DayOfWeek.entries.toTypedArray()

    // Ringing

    @Test
    fun `a one-off alarm rings once and switches itself off`() {
        center.upsert(alarm("a", 6, 30))
        assertEquals("2027-06-01T06:30", time(wakeAt))
        wake()
        assertEquals("a", center.ringing.value?.id)
        assertEquals(1, rung)
        assertFalse(center.alarms.value.single().enabled)
        center.dismiss()
        assertNull(center.ringing.value)
        assertNull(wakeAt)
        assertEquals(listOf("ringing a", "dismissed a"), events)
        center.check()
        assertEquals(1, rung)
    }

    @Test
    fun `a repeating alarm goes on to its next day`() {
        center.upsert(alarm("a", 6, 30, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY))
        wake()
        center.dismiss()
        assertEquals("2027-06-03T06:30", time(wakeAt))
        assertTrue(center.alarms.value.single().enabled)
    }

    @Test
    fun `woken a little late it still rings, long after it does not`() {
        center.upsert(alarm("a", 6, 30, *daily))
        clockTo("2027-06-01T06:40")
        center.check()
        assertEquals("a", center.ringing.value?.id)
        center.dismiss()
        clockTo("2027-06-02T06:41")
        center.check()
        assertNull(center.ringing.value)
        assertEquals("2027-06-03T06:30", time(wakeAt))
    }

    @Test
    fun `of two that are due the later one rings`() {
        center.upsert(alarm("a", 6, 30))
        center.upsert(alarm("b", 6, 32))
        clockTo("2027-06-01T06:33")
        center.check()
        assertEquals("b", center.ringing.value?.id)
        assertEquals(1, rung)
        assertTrue("neither rings again", center.alarms.value.none { it.enabled })
    }

    @Test
    fun `an alarm nobody answers falls silent after ten minutes`() {
        center.upsert(alarm("a", 6, 30, *daily))
        wake()
        minutes(3)
        assertEquals(listOf("ringing a", "unanswered a"), events)
        assertFalse("only the one that insists gets louder", center.insisting.value)
        minutes(7)
        assertEquals("dismissed a", events.last())
        assertNull(center.ringing.value)
        minutes(60)
        assertEquals(3, events.size)
    }

    @Test
    fun `one that insists comes back twice, loud, and then gives up`() {
        center.upsert(alarm("a", 6, 30, *daily).copy(insist = true, snoozeMinutes = 5))
        wake()
        assertFalse(center.insisting.value)
        minutes(3)
        assertTrue(center.insisting.value)
        for (expected in listOf("2027-06-01T06:45", "2027-06-01T07:00")) {
            minutes(10)
            assertEquals("snoozed a", events.last())
            assertFalse(center.insisting.value)
            assertEquals(expected, time(wakeAt))
            assertTrue(center.next.value!!.snoozed)
            wake()
            assertTrue("it comes back loud", center.insisting.value)
        }
        minutes(10)
        assertEquals("dismissed a", events.last())
        assertEquals("2027-06-02T06:30", time(wakeAt))
    }

    @Test
    fun `somebody who snoozes is awake, so the returns are counted anew`() {
        center.upsert(alarm("a", 6, 30, *daily).copy(insist = true, snoozeMinutes = 5))
        wake()
        minutes(10)
        wake()
        center.snooze()
        wake()
        assertFalse(center.insisting.value)
        repeat(2) {
            minutes(10)
            assertEquals("snoozed a", events.last())
            wake()
        }
        minutes(10)
        assertEquals("dismissed a", events.last())
    }

    @Test
    fun `an answered alarm is not silenced later on`() {
        center.upsert(alarm("a", 6, 30, *daily))
        wake()
        center.dismiss()
        val before = events.toList()
        minutes(30)
        assertEquals(before, events)
    }

    @Test
    fun `the one that rings makes way for the next with an event of its own`() {
        center.upsert(alarm("a", 6, 30, *daily).copy(insist = true))
        center.upsert(alarm("b", 6, 32, *daily))
        wake()
        wake()
        assertEquals(listOf("ringing a", "snoozed a", "ringing b"), events)
        minutes(3)
        assertEquals("the watch over the first is off", "unanswered b", events.last())
        center.dismiss()
        assertEquals("2027-06-01T06:41", time(wakeAt))
        center.dismiss()
        assertEquals("dismissed a", events.last())
        assertEquals("2027-06-02T06:30", time(wakeAt))
    }

    @Test
    fun `while one makes way for another it never looks quiet`() {
        for (insist in listOf(true, false)) {
            center.upsert(alarm("a", 6, 30).copy(insist = insist))
            center.upsert(alarm("b", 6, 32))
            clockTo("2027-06-01T06:30")
            center.check()
            val seen = mutableListOf<String?>()
            val watching = CoroutineScope(Dispatchers.Unconfined).launch { center.ringing.collect { seen += it?.id } }
            clockTo("2027-06-01T06:32")
            center.check()
            watching.cancel()
            assertEquals(listOf<String?>("a", "b"), seen)
            assertFalse(center.insisting.value)
            center.dismiss()
            center.dismiss()
            clockTo("2027-06-01T05:00")
            center = center()
        }
    }

    // Snoozing and dismissing

    @Test
    fun `a snoozed alarm comes back after its time, although it is switched off by then`() {
        center.upsert(alarm("a", 6, 30))
        wake()
        center.snooze()
        assertNull(center.ringing.value)
        assertEquals("2027-06-01T06:39", time(wakeAt))
        assertEquals(NextAlarm(center.alarms.value.single(), LocalDateTime.parse("2027-06-01T06:39"), snoozed = true), center.next.value)
        wake()
        assertEquals(listOf("ringing a", "snoozed a", "ringing a"), events)
    }

    @Test
    fun `a snooze can take as long as somebody says, this once`() {
        center.upsert(alarm("a", 6, 30, *daily).copy(snoozeMinutes = 9))
        wake()
        assertTrue(center.handleCommand("""{"command":"snooze","minutes":20}"""))
        assertEquals("2027-06-01T06:50", time(wakeAt))
        wake()
        center.snooze()
        assertEquals("2027-06-01T06:59", time(wakeAt))
    }

    @Test
    fun `dismiss without anything ringing ends the snooze that is not next`() {
        center.upsert(alarm("a", 6, 30).copy(snoozeMinutes = 20))
        center.upsert(alarm("b", 6, 40))
        wake()
        center.snooze()
        assertEquals("b", center.next.value?.alarm?.id)
        assertTrue(center.handleCommand("dismiss"))
        assertEquals("dismissed a", events.last())
        wake()
        assertEquals("b", center.ringing.value?.id)
        center.dismiss()
        assertNull(wakeAt)
    }

    @Test
    fun `without anything to end no command does anything`() {
        center.upsert(alarm("a", 6, 30))
        center.snooze()
        center.dismiss()
        center.dismiss("a")
        assertTrue(center.handleCommand("snooze"))
        assertFalse(center.handleCommand("sing"))
        assertEquals(emptyList<String>(), events)
        assertEquals("2027-06-01T06:30", time(wakeAt))
    }

    // Changing alarms

    @Test
    fun `a changed alarm does not come back from its snooze, one with another sound does`() {
        center.upsert(alarm("a", 6, 30, *daily))
        wake()
        center.snooze()
        center.setSound("a", AlarmSound.OfTablet("content://media/7"))
        assertEquals("2027-06-01T06:39", time(wakeAt))
        assertEquals("content://media/7", center.alarms.value.single().tone)
        center.upsert(center.alarms.value.single().copy(minute = 45))
        assertEquals("2027-06-01T06:45", time(wakeAt))
        assertFalse(center.next.value!!.snoozed)
    }

    @Test
    fun `music leaves the tone and a tone takes the music away`() {
        center.upsert(alarm("a", 6, 30).copy(tone = "content://media/7"))
        val music = AlarmMusic("library://radio/1", "News", AlarmMusic.RADIO)
        center.setSound("a", AlarmSound.OfMusic(music))
        assertEquals(music to "content://media/7", center.alarms.value.single().let { it.music to it.tone })
        center.setSound("a", AlarmSound.OfTablet(""))
        assertEquals(null to "", center.alarms.value.single().let { it.music to it.tone })
        center.setSound("other", AlarmSound.OfTablet("x"))
        assertEquals("", center.alarms.value.single().tone)
    }

    @Test
    fun `a deleted alarm falls silent and does not come back`() {
        center.upsert(alarm("a", 6, 30).copy(insist = true))
        wake()
        minutes(4)
        center.delete("a")
        assertNull(center.ringing.value)
        assertFalse(center.insisting.value)
        minutes(20)
        assertEquals(listOf("ringing a", "unanswered a"), events)
        assertNull(wakeAt)
    }

    @Test
    fun `there are only so many alarms, sorted by time, and ids that are free`() {
        repeat(Alarm.MAX_ALARMS) { n -> assertTrue(center.upsert(alarm(center.newId(), 23 - n % 24, n % 60))) }
        assertFalse(center.upsert(alarm("more", 1, 0)))
        assertTrue("a known one may still change", center.upsert(center.alarms.value.first().copy(name = "x")))
        assertEquals(center.alarms.value.sortedBy { it.time }.map { it.time }, center.alarms.value.map { it.time })
        assertEquals(Alarm.MAX_ALARMS, center.alarms.value.map { it.id }.toSet().size)
        assertEquals(listOf("too many alarms"), center.handleSet("""{"id":"more","time":"06:30"}"""))
    }

    @Test
    fun `skipping leaves out one day and can be taken back`() {
        center.upsert(alarm("a", 6, 30, *daily))
        center.skipNext("a", true)
        assertEquals(LocalDate.of(2027, 6, 1), center.alarms.value.single().skip)
        assertEquals("2027-06-02T06:30", time(wakeAt))
        center.skipNext("a", false)
        assertEquals("2027-06-01T06:30", time(wakeAt))
        center.skipNext("a", true)
        clockTo("2027-06-01T07:00")
        center.check()
        assertEquals(0, rung)
        assertNull("over, and forgotten", center.alarms.value.single().skip)
        center.setEnabled("a", false)
        assertNull(wakeAt)
    }

    @Test
    fun `a restored backup takes the place of all alarms and snoozes`() {
        center.upsert(alarm("a", 6, 30))
        wake()
        center.snooze()
        center.replaceAll(List(Alarm.MAX_ALARMS + 5) { alarm("n$it", 8, 0) } + alarm("n1", 9, 0))
        assertEquals(Alarm.MAX_ALARMS, center.alarms.value.size)
        assertEquals("2027-06-01T08:00", time(wakeAt))
        assertFalse(center.next.value!!.snoozed)
    }

    // From Home Assistant

    @Test
    fun `a message makes, changes, skips and deletes an alarm`() {
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"work","time":"06:30","days":["mon","tue","wed"],"skip_next":true}"""))
        assertEquals("2027-06-02T06:30", time(wakeAt))
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"work","name":"Work"}"""))
        assertEquals("Work" to 3, center.alarms.value.single().let { it.name to it.days.size })
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"work","delete":true}"""))
        assertEquals(emptyList<Alarm>(), center.alarms.value)
        assertEquals(listOf("id: missing"), center.handleSet("""{"delete":true}"""))
        assertEquals(listOf("expected a JSON object"), center.handleSet("[]"))
    }

    @Test
    fun `a message names no sound but the tablet's own, and the one there stays`() {
        center.upsert(alarm("a", 6, 30).copy(tone = "file:///chosen/here.ogg"))
        for (tone in listOf("http://ha.example/x.mp3", "file:///other.ogg", "content://other.app/1")) {
            val errors = center.handleSet("""{"id":"a","time":"07:00","tone":"$tone"}""")
            assertTrue(tone, errors.single().startsWith("tone: only a sound of the tablet's own"))
            assertEquals("file:///chosen/here.ogg", center.alarms.value.single().tone)
        }
        assertEquals("the rest counts", 7, center.alarms.value.single().hour)
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"a","tone":"file:///chosen/here.ogg"}"""))
        center.handleSet("""{"id":"b","time":"07:00","tone":"http://ha.example/x.mp3"}""")
        assertEquals("", center.alarms.value.first { it.id == "b" }.tone)
    }

    @Test
    fun `a vacation silences the repeating alarms that are on, and them only`() {
        center.upsert(alarm("a", 6, 30, *daily))
        center.upsert(alarm("off", 6, 40, *daily).copy(enabled = false))
        center.upsert(alarm("once", 9, 0))
        assertEquals(emptyList<String>(), center.handleVacation("""{"from":"2027-06-01","until":"2027-06-03"}"""))
        assertEquals(listOf("a"), center.alarms.value.filter { it.pause != null }.map { it.id })
        assertEquals(LocalDate.of(2027, 6, 3), center.pausedUntil.value)
        assertEquals("one-off alarms ring all the same", "2027-06-01T09:00", time(wakeAt))
        wake()
        center.dismiss()
        assertEquals("2027-06-04T06:30", time(wakeAt))
        clockTo("2027-06-04T00:01")
        center.check()
        assertNull(center.pausedUntil.value)
        assertNull(center.alarms.value.first { it.id == "a" }.pause)
    }

    @Test
    fun `a vacation that would miss an alarm changes nothing`() {
        center.upsert(alarm("a", 6, 30, *daily))
        val before = center.alarms.value
        for ((message, problem) in listOf(
            """{"until":"2027-05-31"}""" to "until: is over already",
            """{"from":"2027-05-01","until":"2027-05-31"}""" to "until: is over already",
            """{"until":"2027-06-09","alarms":["a","typo"]}""" to "no repeating alarm: typo",
            "rubbish" to VacationCommand.EXPECTED,
        )) assertEquals(message, listOf(problem), center.handleVacation(message))
        assertEquals(before, center.alarms.value)
    }

    // Restarts and clocks

    @Test
    fun `alarms and a snooze outlast a restart`() {
        center.upsert(alarm("a", 6, 30, *daily).copy(name = "Early"))
        wake()
        center.snooze()
        center = center()
        center.start()
        assertEquals("Early", center.alarms.value.single().name)
        assertEquals("2027-06-01T06:39", time(wakeAt))
        assertTrue(center.next.value!!.snoozed)
    }

    @Test
    fun `an alarm that became due while the tablet restarted still rings`() {
        center.upsert(alarm("a", 6, 30))
        clockTo("2027-06-01T06:34")
        center = center()
        center.start()
        assertEquals("a", center.ringing.value?.id)
    }

    @Test
    fun `after days without power nothing old rings`() {
        center.upsert(alarm("a", 6, 30, *daily))
        center.upsert(alarm("once", 6, 0))
        clockTo("2027-06-05T12:00")
        center = center()
        center.start()
        assertEquals(0, rung)
        assertEquals("2027-06-06T06:30", time(wakeAt))
    }

    @Test
    fun `a damaged file is an empty list and not a crash`() {
        for (text in listOf("", "{", "[]", """{"alarms":5,"snoozed":[],"checked_until":"x"}""", """{"alarms":[{}],"snoozed":{"a":"x"}}""")) {
            file.writeText(text)
            center = center()
            center.start()
            assertEquals(text, emptyList<Alarm>(), center.alarms.value)
        }
    }

    @Test
    fun `a clock that was ahead does not swallow the alarms until it is reached`() {
        clockTo("2029-01-01T00:00")
        center.upsert(alarm("a", 6, 30, *daily))
        clockTo("2027-06-01T05:00")
        center = center()
        center.start()
        wake()
        assertEquals("a", center.ringing.value?.id)
    }

    @Test
    fun `in the hour that comes twice an alarm rings once and the clock is not asked for a time that is over`() {
        offset = Instant.parse("2027-10-31T01:05:00Z").toEpochMilli() - scope.currentTime
        center = center()
        center.upsert(alarm("a", 2, 30))
        assertTrue(wakeAt!! > now())
        wake()
        assertEquals(1, rung)
        assertEquals(LocalDate.of(2027, 11, 1), Instant.ofEpochMilli(now()).atZone(berlin).toLocalDate())
    }

    @Test
    fun `the last change of an alarm is known, and tidying up is none`() {
        center.upsert(alarm("a", 6, 30, *daily))
        val first = now()
        assertEquals(mapOf("a" to first), center.marks.changed)
        offset += 1_000
        // The tone and how loud the music gets are the tablet's own.
        center.upsert(center.alarms.value.single().copy(tone = "content://media/7", musicVolume = 90))
        assertEquals(mapOf("a" to first), center.marks.changed)
        center.skipNext("a", true)
        val skipped = now()
        assertEquals(mapOf("a" to skipped), center.marks.changed)
        clockTo("2027-06-03T05:00")
        center.check()
        assertNull(center.alarms.value.single().skip)
        assertEquals(mapOf("a" to skipped), center.marks.changed)
        // It is still known after a restart of the launcher.
        assertEquals(center.marks, center().marks)
    }

    @Test
    fun `a deleted alarm stays known as deleted, and its id is not given away`() {
        val id = center.newId()
        center.upsert(alarm(id, 6, 30))
        center.delete(id)
        assertEquals(AlarmMarks(emptyMap(), mapOf(id to now() + 1)), center.marks)
        assertTrue(center.newId() != id)
        center.delete("never_there")
        assertEquals(setOf(id), center.marks.deleted.keys)
        center.upsert(alarm(id, 7, 0))
        assertTrue(center.marks.deleted.isEmpty())
        // A backup is old, and deletes nothing for others.
        center.upsert(alarm("b", 7, 0))
        center.replaceAll(listOf(alarm(id, 6, 0)))
        assertEquals(AlarmMarks(), center.marks)
    }

    @Test
    fun `a one-off alarm that rang was changed by that`() {
        center.upsert(alarm("a", 6, 30))
        clockTo("2027-06-01T06:30")
        center.check()
        assertEquals(mapOf("a" to now()), center.marks.changed)
    }

    @Test
    fun `a change handed on from another tablet keeps its time, which cannot lie ahead`() {
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"a","time":"06:30","changed":5}"""))
        assertEquals(mapOf("a" to 5L), center.marks.changed)
        center.handleSet("""{"id":"a","time":"06:40","changed":${now() + 60_000}}""")
        assertEquals(mapOf("a" to now()), center.marks.changed)
        // What was so before this tablet's own last change comes too late.
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"a","time":"07:00","changed":${now() - 1}}"""))
        assertEquals(40, center.alarms.value.single().minute)
    }

    @Test
    fun `whoever hears of a change handed on finds its own time, also with a day left out`() {
        val seen = mutableListOf<Long?>()
        val job = scope.launch(Dispatchers.Unconfined) { center.alarms.collect { seen += center.marks.changed["a"] } }
        center.handleSet("""{"id":"a","time":"06:30","days":["tue"],"skip_next":true,"changed":5}""")
        assertEquals(listOf(null, 5L), seen)
        assertEquals(LocalDate.of(2027, 6, 1), center.alarms.value.single().skip)
        job.cancel()
    }

    @Test
    fun `an older state does not bring a deleted alarm back, a later one does`() {
        center.upsert(alarm("a", 6, 30))
        center.delete("a")
        // After the change before it, even within the same millisecond.
        val deleted = now() + 1
        assertEquals(emptyList<String>(), center.handleSet("""{"id":"a","time":"06:30","changed":$deleted}"""))
        assertEquals(AlarmMarks(emptyMap(), mapOf("a" to deleted)), center.marks)
        assertTrue(center.alarms.value.isEmpty())
        offset += 1_000
        center.handleSet("""{"id":"a","time":"06:30","changed":${now()}}""")
        assertEquals(1, center.alarms.value.size)
    }

    @Test
    fun `a time that is none is refused`() {
        for (bad in listOf("\"soon\"", "null", "{}")) {
            assertEquals(listOf("changed: expected a time in milliseconds"), center.handleSet("""{"id":"a","time":"06:30","changed":$bad}"""))
        }
        assertTrue(center.alarms.value.isEmpty())
    }

    @Test
    fun `what was done while the clock was ahead does not win for ever`() {
        val right = now()
        offset += 3 * 3_600_000L
        center.upsert(alarm("a", 6, 30))
        center.upsert(alarm("b", 6, 30))
        center.delete("b")
        offset = right + 1_000 - scope.currentTime
        val ahead = center.marks
        center.check()
        assertEquals("nobody knows yet which clock was right", ahead, center.marks)
        val reported = ArrayList<AlarmMarks>()
        val listener = scope.launch { center.known.collect { reported += it.second } }
        scope.runCurrent()
        center.clockIsRight()
        scope.runCurrent()
        listener.cancel()
        assertEquals(AlarmMarks(mapOf("a" to now()), mapOf("b" to now())), center.marks)
        assertEquals("heard of, although the alarms are the same", listOf(ahead, center.marks), reported)
        assertEquals(center.marks, center().marks)
        offset += 1_000
        center.handleSet("""{"id":"a","time":"07:10","changed":${now()}}""")
        assertEquals(10, center.alarms.value.single().minute)
    }

    @Test
    fun `a clock that is behind does not make a change look older than the one before`() {
        center.upsert(alarm("a", 6, 30))
        val first = now()
        offset -= 90 * 86_400_000L
        assertEquals(mapOf("a" to first), center().marks.changed)
        center.upsert(alarm("a", 6, 45))
        assertEquals(mapOf("a" to first + 1), center.marks.changed)
        center.delete("a")
        assertEquals(mapOf("a" to first + 2), center.marks.deleted)
        center.upsert(alarm("a", 6, 50))
        assertEquals(mapOf("a" to first + 3), center.marks.changed)
    }

    @Test
    fun `snooze for one alarm leaves another alone, and it is said whether somebody answered`() {
        center.upsert(alarm("a", 6, 30))
        clockTo("2027-06-01T06:30")
        center.check()
        assertTrue(center.handleCommand("""{"command":"snooze","id":"b"}"""))
        assertEquals("a", center.ringing.value?.id)
        assertTrue(center.handleCommand("""{"command":"snooze","id":"a"}"""))
        assertNull(center.ringing.value)
        assertTrue(nobody.isEmpty())
        clockTo("2027-06-01T06:39")
        center.check()
        scope.advanceTimeBy(11 * 60_000L)
        assertEquals("dismissed a", events.last())
        assertEquals(listOf("a"), nobody)
    }
}
