// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmScheduleTest {
    private val everyDay = DayOfWeek.entries.toSet()
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) = LocalDateTime.of(year, month, day, hour, minute, second)
    private fun daily(hour: Int, minute: Int) = Alarm("a", hour = hour, minute = minute, days = everyDay)

    // 2026-12-24 is a Thursday.
    private val thursdayAfternoon = at(2026, 12, 24, 15, 0)

    @Test
    fun `an alarm set for this very minute waits for the next day`() {
        val alarm = Alarm("a", hour = 15, minute = 0)
        assertEquals(at(2026, 12, 25, 15, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertEquals(at(2026, 12, 24, 15, 0), AlarmSchedule.next(alarm, thursdayAfternoon.minusSeconds(1)))
    }

    @Test
    fun `midnight belongs to the next day`() {
        assertEquals(at(2026, 12, 25, 0, 0), AlarmSchedule.next(Alarm("a", hour = 0, minute = 0), at(2026, 12, 24, 23, 59, 59)))
        assertEquals(at(2026, 12, 25, 0, 0), AlarmSchedule.next(daily(0, 0), at(2026, 12, 24, 0, 0)))
        assertEquals(at(2026, 12, 24, 23, 59), AlarmSchedule.next(daily(23, 59), at(2026, 12, 24, 0, 0)))
    }

    @Test
    fun `a weekly alarm whose time is over today rings a week later`() {
        val alarm = Alarm("a", hour = 6, minute = 30, days = setOf(THURSDAY))
        assertEquals(at(2026, 12, 31, 6, 30), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertEquals(at(2026, 12, 24, 6, 30), AlarmSchedule.next(alarm, at(2026, 12, 24, 6, 29, 59)))
    }

    @Test
    fun `a weekly alarm whose next day is left out rings the week after`() {
        val alarm = Alarm("a", hour = 6, minute = 30, days = setOf(THURSDAY), skip = LocalDate.of(2026, 12, 31))
        assertEquals(at(2027, 1, 7, 6, 30), AlarmSchedule.next(alarm, thursdayAfternoon))
    }

    @Test
    fun `a day left out that is no day of the alarm changes nothing`() {
        val alarm = Alarm("a", hour = 6, minute = 30, days = setOf(MONDAY), skip = LocalDate.of(2026, 12, 25))
        assertEquals(at(2026, 12, 28, 6, 30), AlarmSchedule.next(alarm, thursdayAfternoon))
    }

    @Test
    fun `the year changes between two rings`() {
        assertEquals(at(2027, 1, 1, 6, 0), AlarmSchedule.next(daily(6, 0), at(2026, 12, 31, 6, 0)))
        assertEquals(at(2027, 1, 1, 0, 5), AlarmSchedule.next(Alarm("a", hour = 0, minute = 5), at(2026, 12, 31, 23, 58)))
    }

    @Test
    fun `the twenty-ninth of February is a day like any other in a leap year`() {
        assertEquals(at(2028, 2, 29, 6, 0), AlarmSchedule.next(daily(6, 0), at(2028, 2, 28, 6, 0)))
        assertEquals(at(2028, 3, 1, 6, 0), AlarmSchedule.next(daily(6, 0), at(2028, 2, 29, 6, 0)))
        assertEquals(at(2027, 3, 1, 6, 0), AlarmSchedule.next(daily(6, 0), at(2027, 2, 28, 6, 0)))
        val once = Alarm("a", hour = 7, minute = 0, date = LocalDate.of(2028, 2, 29))
        assertEquals(at(2028, 2, 29, 7, 0), AlarmSchedule.next(once, at(2027, 12, 1, 0, 0)))
    }

    @Test
    fun `a date that is over never rings and is switched off`() {
        val alarm = Alarm("a", hour = 7, minute = 0, date = LocalDate.of(2026, 12, 23))
        assertNull(AlarmSchedule.next(alarm, thursdayAfternoon))
        assertFalse(AlarmSchedule.settle(alarm, thursdayAfternoon).enabled)
        // Not yet: it is today, later.
        val today = alarm.copy(hour = 15, minute = 1, date = LocalDate.of(2026, 12, 24))
        assertTrue(AlarmSchedule.settle(today, thursdayAfternoon).enabled)
    }

    @Test
    fun `an alarm without a date and days is never switched off by tidying`() {
        val alarm = Alarm("a", hour = 7, minute = 0)
        assertEquals(alarm, AlarmSchedule.settle(alarm, thursdayAfternoon))
    }

    @Test
    fun `a date is ignored on an alarm that repeats`() {
        val alarm = Alarm("a", hour = 7, minute = 0, days = setOf(SATURDAY), date = LocalDate.of(2026, 1, 1))
        assertEquals(at(2026, 12, 26, 7, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertTrue(AlarmSchedule.settle(alarm, thursdayAfternoon).enabled)
    }

    @Test
    fun `a vacation that begins today silences the alarm that is still to come today`() {
        val alarm = daily(18, 0).copy(pause = AlarmPause(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 26)))
        assertEquals(at(2026, 12, 27, 18, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
    }

    @Test
    fun `a vacation that begins tomorrow leaves today's alarm`() {
        val alarm = daily(18, 0).copy(pause = AlarmPause(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26)))
        assertEquals(at(2026, 12, 24, 18, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertEquals(at(2026, 12, 27, 18, 0), AlarmSchedule.next(alarm, at(2026, 12, 24, 18, 0)))
    }

    @Test
    fun `a vacation that ended yesterday no longer counts and is forgotten`() {
        val alarm = daily(18, 0).copy(pause = AlarmPause(null, LocalDate.of(2026, 12, 23)))
        assertEquals(at(2026, 12, 24, 18, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertNull(AlarmSchedule.settle(alarm, thursdayAfternoon).pause)
        // Its last day is not over until midnight.
        val lastDay = alarm.copy(pause = AlarmPause(null, LocalDate.of(2026, 12, 24)))
        assertEquals(lastDay, AlarmSchedule.settle(lastDay, at(2026, 12, 24, 23, 59, 59)))
    }

    @Test
    fun `a vacation of one day leaves out just that day`() {
        val day = LocalDate.of(2026, 12, 25)
        assertEquals(at(2026, 12, 26, 6, 0), AlarmSchedule.next(daily(6, 0).copy(pause = AlarmPause(day, day)), thursdayAfternoon))
    }

    @Test
    fun `a long vacation that begins after a day left out is looked past`() {
        // Weekly on Thursdays: the 31st is left out, and from 3 January the alarm is paused for three months.
        val alarm = Alarm(
            "a", hour = 6, minute = 0, days = setOf(THURSDAY), skip = LocalDate.of(2026, 12, 31),
            pause = AlarmPause(LocalDate.of(2027, 1, 3), LocalDate.of(2027, 3, 31)),
        )
        assertEquals(at(2027, 4, 1, 6, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
    }

    @Test
    fun `the day after a vacation may be the day left out`() {
        val alarm = Alarm(
            "a", hour = 6, minute = 0, days = setOf(SUNDAY), skip = LocalDate.of(2027, 3, 7),
            pause = AlarmPause(null, LocalDate.of(2027, 3, 6)),
        )
        assertEquals(at(2027, 3, 14, 6, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
    }

    @Test
    fun `a vacation says nothing of alarms that are off or do not repeat`() {
        val pause = AlarmPause(null, LocalDate.of(2026, 12, 30))
        val today = LocalDate.of(2026, 12, 24)
        assertNull(AlarmSchedule.pausedUntil(listOf(daily(6, 0).copy(pause = pause, enabled = false)), today))
        assertNull(AlarmSchedule.pausedUntil(listOf(Alarm("a", hour = 6, minute = 0, pause = pause)), today))
        // One that begins tomorrow is not on yet.
        assertNull(AlarmSchedule.pausedUntil(listOf(daily(6, 0).copy(pause = AlarmPause(today.plusDays(1), today.plusDays(3)))), today))
        assertEquals(pause.until, AlarmSchedule.pausedUntil(listOf(daily(6, 0).copy(pause = pause)), today))
    }

    @Test
    fun `a pause on an alarm that does not repeat is dropped and does not silence it`() {
        val alarm = Alarm("a", hour = 18, minute = 0, pause = AlarmPause(null, LocalDate.of(2026, 12, 30)))
        assertEquals(at(2026, 12, 24, 18, 0), AlarmSchedule.next(alarm, thursdayAfternoon))
        assertNull(AlarmSchedule.settle(alarm, thursdayAfternoon).pause)
    }

    @Test
    fun `of two alarms at the same time one is next`() {
        val list = listOf(Alarm("b", hour = 16, minute = 0), Alarm("a", hour = 16, minute = 0))
        assertEquals(at(2026, 12, 24, 16, 0), AlarmSchedule.next(list, thursdayAfternoon)?.second)
        assertNull(AlarmSchedule.next(emptyList(), thursdayAfternoon))
    }

    // The clock of a zone.

    private val berlin = ZoneId.of("Europe/Berlin")
    private val newYork = ZoneId.of("America/New_York")
    private fun moment(text: String) = Instant.parse(text)

    @Test
    fun `on an ordinary day moments and clock times agree`() {
        val alarms = listOf(
            daily(6, 30), Alarm("b", hour = 23, minute = 59), Alarm("c", hour = 0, minute = 0, days = setOf(MONDAY)),
            Alarm("d", hour = 7, minute = 0, date = LocalDate.of(2026, 12, 31)),
            Alarm("e", hour = 7, minute = 0, date = LocalDate.of(2026, 12, 1)),
        )
        for (zone in listOf(berlin, newYork, ZoneId.of("UTC"), ZoneId.of("Asia/Kolkata"))) {
            val now = thursdayAfternoon.atZone(zone).toInstant()
            for (alarm in alarms) {
                assertEquals("$zone ${alarm.id}", AlarmSchedule.next(alarm, thursdayAfternoon), AlarmSchedule.next(alarm, now, zone))
                assertEquals("$zone ${alarm.id}", AlarmSchedule.settle(alarm, thursdayAfternoon), AlarmSchedule.settle(alarm, now, zone))
            }
        }
    }

    @Test
    fun `winter time rings an hour later in the world's time than summer time`() {
        assertEquals(moment("2027-01-15T05:30:00Z"), AlarmSchedule.moment(at(2027, 1, 15, 6, 30), berlin))
        assertEquals(moment("2027-07-15T04:30:00Z"), AlarmSchedule.moment(at(2027, 7, 15, 6, 30), berlin))
        assertEquals(moment("2027-07-15T10:30:00Z"), AlarmSchedule.moment(at(2027, 7, 15, 6, 30), newYork))
    }

    @Test
    fun `the night the clock is put forward is an hour shorter for the alarm in the morning`() {
        // Berlin, 28 March 2027: 02:00 becomes 03:00.
        val evening = moment("2027-03-27T21:00:00Z")
        val next = AlarmSchedule.next(listOf(daily(6, 30)), evening, berlin)
        assertEquals(moment("2027-03-28T04:30:00Z"), next?.second)
    }

    @Test
    fun `a time the clock skips rings at the jump`() {
        val alarm = daily(2, 30)
        val evening = moment("2027-03-27T21:00:00Z")
        val jump = moment("2027-03-28T01:00:00Z")
        assertEquals(at(2027, 3, 28, 2, 30), AlarmSchedule.next(alarm, evening, berlin))
        assertEquals(jump, AlarmSchedule.moment(at(2027, 3, 28, 2, 30), berlin))
        assertNull(AlarmSchedule.dueAt(alarm, evening, jump.minusMillis(1), berlin))
        assertEquals(jump, AlarmSchedule.dueAt(alarm, evening, jump, berlin))
        // New York, 14 March 2027.
        assertEquals(moment("2027-03-14T07:00:00Z"), AlarmSchedule.moment(at(2027, 3, 14, 2, 30), newYork))
    }

    @Test
    fun `a skipped time rings once however often it is looked at`() {
        val alarm = daily(2, 30)
        val jump = moment("2027-03-28T01:00:00Z")
        // Looked at ten minutes after the jump, when the clock shows 03:10: it has rung, and is not due again.
        val later = jump.plusSeconds(600)
        assertEquals(at(2027, 3, 29, 2, 30), AlarmSchedule.next(alarm, jump, berlin))
        assertNull(AlarmSchedule.dueAt(alarm, jump, later, berlin))
        assertNull(AlarmSchedule.dueAt(alarm, later, later.plusSeconds(3600), berlin))
    }

    @Test
    fun `an alarm set after the jump for a time that was skipped is for the next day`() {
        val tenPastThree = moment("2027-03-28T01:10:00Z")
        assertEquals(at(2027, 3, 29, 2, 30), AlarmSchedule.next(Alarm("a", hour = 2, minute = 30), tenPastThree, berlin))
    }

    @Test
    fun `a day left out and a date are not over before the jump on the day the clock is put forward`() {
        val beforeJump = moment("2027-03-28T00:59:00Z")
        val jump = moment("2027-03-28T01:00:00Z")
        val day = LocalDate.of(2027, 3, 28)
        val skipped = daily(2, 30).copy(skip = day)
        assertEquals(skipped, AlarmSchedule.settle(skipped, beforeJump, berlin))
        assertNull(AlarmSchedule.settle(skipped, jump, berlin).skip)
        assertEquals(at(2027, 3, 29, 2, 30), AlarmSchedule.next(skipped, beforeJump, berlin))
        val once = Alarm("a", hour = 2, minute = 30, date = day)
        assertTrue(AlarmSchedule.settle(once, beforeJump, berlin).enabled)
        assertFalse(AlarmSchedule.settle(once, jump, berlin).enabled)
    }

    @Test
    fun `a time that comes twice rings the first time only`() {
        // Berlin, 31 October 2027: 03:00 becomes 02:00 again.
        val alarm = daily(2, 30)
        val first = moment("2027-10-31T00:30:00Z")
        val second = moment("2027-10-31T01:30:00Z")
        val evening = moment("2027-10-30T20:00:00Z")
        assertEquals(first, AlarmSchedule.dueAt(alarm, evening, first, berlin))
        // From then on it is tomorrow's turn, also when the clock shows 02:30 for the second time.
        assertEquals(at(2027, 11, 1, 2, 30), AlarmSchedule.next(alarm, first, berlin))
        assertNull(AlarmSchedule.dueAt(alarm, first, second.plusSeconds(60), berlin))
        assertNull(AlarmSchedule.dueAt(alarm, second.minusSeconds(600), second.plusSeconds(60), berlin))
        // New York, 7 November 2027: 01:30 comes twice.
        assertEquals(moment("2027-11-07T05:30:00Z"), AlarmSchedule.moment(at(2027, 11, 7, 1, 30), newYork))
    }

    @Test
    fun `an alarm set in the hour that comes twice lies ahead and not in the past`() {
        // The clock shows 02:05 for the second time; the first 02:30 was 35 minutes ago.
        val secondFivePastTwo = moment("2027-10-31T01:05:00Z")
        val next = AlarmSchedule.next(listOf(Alarm("a", hour = 2, minute = 30)), secondFivePastTwo, berlin)
        assertTrue(next!!.second.isAfter(secondFivePastTwo))
        assertEquals(moment("2027-11-01T01:30:00Z"), next.second)
        // A time after that hour is still today's.
        assertEquals(moment("2027-10-31T02:10:00Z"), AlarmSchedule.next(listOf(Alarm("a", hour = 3, minute = 10)), secondFivePastTwo, berlin)?.second)
    }

    @Test
    fun `the night the clock is put back is an hour longer for the alarm in the morning`() {
        val evening = moment("2027-10-30T20:00:00Z")
        assertEquals(moment("2027-10-31T05:30:00Z"), AlarmSchedule.next(listOf(daily(6, 30)), evening, berlin)?.second)
    }

    @Test
    fun `nothing is due when the clock was set back`() {
        val now = moment("2027-06-01T10:00:00Z")
        assertNull(AlarmSchedule.dueAt(daily(12, 0), now.plusSeconds(7200), now, berlin))
    }

    @Test
    fun `what became due while the tablet was off is found, the latest ring of it`() {
        val from = moment("2027-06-01T03:00:00Z")
        val now = moment("2027-06-01T10:00:00Z")
        assertEquals(moment("2027-06-01T04:30:00Z"), AlarmSchedule.dueAt(daily(6, 30), from, now, berlin))
        assertNull(AlarmSchedule.dueAt(daily(6, 30).copy(enabled = false), from, now, berlin))
        assertNull(AlarmSchedule.dueAt(daily(13, 0), from, now, berlin))
    }

    @Test
    fun `the first of several alarms is the one whose moment comes first`() {
        val list = listOf(daily(7, 0).copy(id = "late"), daily(6, 0).copy(id = "early"), daily(5, 0).copy(id = "off", enabled = false))
        val next = AlarmSchedule.next(list, moment("2027-06-01T10:00:00Z"), berlin)
        assertEquals("early", next?.first?.id)
        assertEquals(moment("2027-06-02T04:00:00Z"), next?.second)
        assertNull(AlarmSchedule.next(emptyList(), moment("2027-06-01T10:00:00Z"), berlin))
    }
}
