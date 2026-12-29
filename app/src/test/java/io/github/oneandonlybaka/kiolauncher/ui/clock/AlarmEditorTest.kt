// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmPause
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSchedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmEditorTest {
    private val today = LocalDate.of(2026, 3, 6)
    private val alarm = Alarm(id = "a", hour = 6, minute = 30)

    private val berlin = ZoneId.of("Europe/Berlin")
    private val newYork = ZoneId.of("America/New_York")
    private val noon = today.atTime(12, 0).atZone(berlin).toInstant()
    private fun moment(text: String) = Instant.parse(text)
    private fun at(hour: Int, minute: Int) = Alarm(id = "a", hour = hour, minute = minute)
    private fun day(month: Int, day: Int) = LocalDate.of(2027, month, day)

    @Test
    fun `a one-off alarm is for today while its time is ahead and for tomorrow from then on`() {
        val noon = moment("2027-06-01T10:00:00Z")
        assertEquals(day(6, 1), at(18, 0).dayWithoutDate(noon, berlin))
        assertEquals(day(6, 2), at(6, 30).dayWithoutDate(noon, berlin))
        assertEquals(day(6, 2), at(12, 0).dayWithoutDate(noon, berlin))
        // Whatever the alarm being edited is otherwise: off, repeating until a moment ago, or with an old date.
        val edited = at(18, 0).copy(enabled = false, days = setOf(DayOfWeek.FRIDAY), date = day(1, 1))
        assertEquals(day(6, 1), edited.dayWithoutDate(noon, berlin))
    }

    @Test
    fun `in the hour that comes twice a time in it is for tomorrow once it has been`() {
        // Berlin, 31 October 2027: 03:00 becomes 02:00 again. The clock shows 02:05 for the second time.
        val secondFivePastTwo = moment("2027-10-31T01:05:00Z")
        assertEquals(day(11, 1), at(2, 30).dayWithoutDate(secondFivePastTwo, berlin))
        assertEquals(day(10, 31), at(3, 10).dayWithoutDate(secondFivePastTwo, berlin))
        // The first time round it is still to come.
        assertEquals(day(10, 31), at(2, 30).dayWithoutDate(moment("2027-10-31T00:05:00Z"), berlin))
        // New York, 7 November 2027: 02:00 becomes 01:00 again.
        val secondFivePastOne = moment("2027-11-07T06:05:00Z")
        assertEquals(day(11, 8), at(1, 30).dayWithoutDate(secondFivePastOne, newYork))
        assertEquals(day(11, 7), at(2, 10).dayWithoutDate(secondFivePastOne, newYork))
        assertEquals(day(11, 7), at(1, 30).dayWithoutDate(moment("2027-11-07T05:05:00Z"), newYork))
    }

    @Test
    fun `a time the clock skips is for today before the jump and for tomorrow after it`() {
        // Berlin, 28 March 2027: 02:00 becomes 03:00.
        assertEquals(day(3, 28), at(2, 30).dayWithoutDate(moment("2027-03-28T00:50:00Z"), berlin))
        assertEquals(day(3, 29), at(2, 30).dayWithoutDate(moment("2027-03-28T01:05:00Z"), berlin))
        assertEquals(day(3, 28), at(3, 30).dayWithoutDate(moment("2027-03-28T01:05:00Z"), berlin))
        // New York, 14 March 2027: 02:00 becomes 03:00.
        assertEquals(day(3, 14), at(2, 30).dayWithoutDate(moment("2027-03-14T06:50:00Z"), newYork))
        assertEquals(day(3, 15), at(2, 30).dayWithoutDate(moment("2027-03-14T07:05:00Z"), newYork))
        assertEquals(day(3, 14), at(3, 30).dayWithoutDate(moment("2027-03-14T07:05:00Z"), newYork))
    }

    @Test
    fun `the editor names the day the schedule rings on`() {
        val moments = listOf(
            "2027-10-31T00:05:00Z", "2027-10-31T01:05:00Z", "2027-11-07T05:05:00Z", "2027-11-07T06:05:00Z",
            "2027-03-28T00:50:00Z", "2027-03-28T01:05:00Z", "2027-03-14T06:50:00Z", "2027-03-14T07:05:00Z",
        ).map(::moment)
        for (zone in listOf(berlin, newYork)) for (now in moments) for (hour in 0..4) for (minute in listOf(0, 5, 30, 59)) {
            val alarm = at(hour, minute)
            val rings = AlarmSchedule.next(listOf(alarm), now, zone)!!.second.atZone(zone).toLocalDate()
            // A skipped time rings at the jump, which is the same day.
            assertEquals("$zone $now $hour:$minute", rings, alarm.dayWithoutDate(now, zone))
        }
    }

    @Test
    fun `the next day of a repeating alarm follows the same rule, and counts a day left out`() {
        val daily = at(2, 30).copy(days = DayOfWeek.entries.toSet())
        val secondFivePastTwo = moment("2027-10-31T01:05:00Z")
        assertEquals(day(11, 1), daily.nextRepeatDay(secondFivePastTwo, berlin))
        assertEquals(day(10, 31), daily.nextRepeatDay(moment("2027-10-31T00:05:00Z"), berlin))
        assertEquals(day(11, 8), at(1, 30).copy(days = DayOfWeek.entries.toSet()).nextRepeatDay(moment("2027-11-07T06:05:00Z"), newYork))
        // The switch that leaves the day out stays on the day it is about, and works on an alarm that is off.
        assertEquals(day(11, 1), daily.copy(skip = day(11, 1), enabled = false).nextRepeatDay(secondFivePastTwo, berlin))
        assertNull(at(2, 30).nextRepeatDay(secondFivePastTwo, berlin))
    }

    @Test
    fun aDateStillToComeIsKept() {
        val tomorrow = today.plusDays(1)
        assertEquals(tomorrow, alarm.copy(date = tomorrow).readyToSave(noon, berlin).date)
        assertEquals(today, alarm.copy(hour = 18, date = today).readyToSave(noon, berlin).date)
    }

    @Test
    fun aDateThatIsOverIsDropped() {
        assertNull(alarm.copy(date = today).readyToSave(noon, berlin).date)
        assertNull(alarm.copy(date = today.minusDays(1)).readyToSave(noon, berlin).date)
    }

    /** A date kept although the schedule counts it as over would switch the alarm off instead of ringing it tomorrow. */
    @Test
    fun aDateInTheHourThatComesTwiceIsOverOnceItHasBeen() {
        val dated = at(2, 30).copy(date = day(10, 31), enabled = false)
        assertEquals(day(10, 31), dated.readyToSave(moment("2027-10-31T00:05:00Z"), berlin).date)
        assertNull(dated.readyToSave(moment("2027-10-31T01:05:00Z"), berlin).date)
    }

    @Test
    fun aRepeatingAlarmHasNoDateButKeepsTheDayLeftOut() {
        val skip = LocalDate.of(2026, 3, 9)
        val saved = alarm.copy(days = setOf(DayOfWeek.MONDAY), date = today.plusDays(1), skip = skip).readyToSave(noon, berlin)
        assertNull(saved.date)
        assertEquals(skip, saved.skip)
    }

    @Test
    fun onlyARepeatingAlarmKeepsItsPause() {
        val paused = alarm.copy(pause = AlarmPause(today, today.plusDays(5)))
        assertNull(paused.readyToSave(noon, berlin).pause)
        assertEquals(paused.pause, paused.copy(days = setOf(DayOfWeek.MONDAY)).readyToSave(noon, berlin).pause)
    }

    @Test
    fun aOneOffAlarmLeavesNoDayOut() {
        assertNull(alarm.copy(skip = today.plusDays(1)).readyToSave(noon, berlin).skip)
    }
}
