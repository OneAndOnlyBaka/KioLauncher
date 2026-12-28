// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.LocalDate
import java.time.LocalDateTime

class AlarmTest {
    // 2026-12-24 is a Thursday
    private val now = LocalDateTime.of(2026, 12, 24, 15, 0)
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test fun oneOffWithoutDateRingsAtNextOccurrence() {
        assertEquals(LocalDateTime.of(2026, 12, 24, 18, 30), AlarmSchedule.next(Alarm("a", hour = 18, minute = 30), now))
        assertEquals(LocalDateTime.of(2026, 12, 25, 6, 30), AlarmSchedule.next(Alarm("a", hour = 6, minute = 30), now))
    }

    @Test fun nextAlarmIsNearFromADayBefore() {
        val next = NextAlarm(Alarm("a", hour = 15, minute = 0), now.plusDays(1), snoozed = false)
        assertTrue(next.isNear(now))
        assertFalse(next.isNear(now.minusMinutes(1)))
        assertTrue(next.isNear(now.plusHours(23)))
    }

    @Test fun oneOffWithDate() {
        val alarm = Alarm("a", hour = 7, minute = 0, date = LocalDate.of(2026, 12, 31))
        assertEquals(LocalDateTime.of(2026, 12, 31, 7, 0), AlarmSchedule.next(alarm, now))
        assertNull(AlarmSchedule.next(alarm, LocalDateTime.of(2026, 12, 31, 7, 0)))
        assertFalse(AlarmSchedule.settle(alarm, LocalDateTime.of(2026, 12, 31, 7, 1)).enabled)
    }

    @Test fun weekdaysAndSkip() {
        val alarm = Alarm("a", hour = 6, minute = 30, days = setOf(MONDAY, THURSDAY, FRIDAY))
        assertEquals(LocalDateTime.of(2026, 12, 25, 6, 30), AlarmSchedule.next(alarm, now))
        val skipped = alarm.copy(skip = LocalDate.of(2026, 12, 25))
        assertEquals(LocalDateTime.of(2026, 12, 28, 6, 30), AlarmSchedule.next(skipped, now))
        assertNull(AlarmSchedule.settle(skipped, LocalDateTime.of(2026, 12, 25, 6, 30)).skip)
        assertEquals(skipped, AlarmSchedule.settle(skipped, now))
    }

    @Test fun disabledNeverRings() = assertNull(AlarmSchedule.next(Alarm("a", hour = 6, minute = 0, enabled = false), now))

    @Test fun nextOfSeveral() {
        val list = listOf(Alarm("late", hour = 23, minute = 0), Alarm("soon", hour = 16, minute = 0), Alarm("off", hour = 15, minute = 30, enabled = false))
        assertEquals("soon", AlarmSchedule.next(list, now)?.first?.id)
    }

    @Test fun jsonRoundTrip() {
        val alarm = Alarm("werktags", "Werktags", 6, 30, true, setOf(MONDAY, FRIDAY), null, LocalDate.of(2026, 12, 25), tone = "content://x", snoozeMinutes = 5)
        assertEquals(listOf(alarm), AlarmJson.decodeList(AlarmJson.encode(listOf(alarm))))
    }

    @Test fun mergeCreatesAndUpdates() {
        val created = AlarmJson.merge(null, json("""{"id":"a","time":"06:30","days":["mon","Friday"],"name":"Early"}"""))
        assertTrue(created.errors.isEmpty())
        assertEquals(Alarm("a", "Early", 6, 30, days = setOf(MONDAY, FRIDAY)), created.alarm)
        val updated = AlarmJson.merge(created.alarm, json("""{"id":"a","enabled":false,"bogus":1,"snooze_minutes":500}"""))
        assertEquals(created.alarm!!.copy(enabled = false), updated.alarm)
        assertEquals(2, updated.errors.size)
    }

    private val daily = Alarm("a", hour = 6, minute = 30, days = java.time.DayOfWeek.entries.toSet())
    private fun day(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test fun pausedDaysAreLeftOutFirstAndLastIncluded() {
        val paused = daily.copy(pause = AlarmPause(day(12, 26), day(12, 28)))
        assertEquals(day(12, 25).atTime(6, 30), AlarmSchedule.next(paused, now))
        assertEquals(day(12, 29).atTime(6, 30), AlarmSchedule.next(paused, day(12, 25).atTime(7, 0)))
        assertEquals(day(12, 29).atTime(6, 30), AlarmSchedule.next(paused, day(12, 28).atTime(5, 0)))
    }

    @Test fun aPauseMayLastLongerThanTheDaysSearched() {
        val monday = daily.copy(days = setOf(MONDAY), pause = AlarmPause(null, day(3, 1, 2027)))
        // 2027-03-01 is a Monday, so it is the one after.
        assertEquals(day(3, 8, 2027).atTime(6, 30), AlarmSchedule.next(monday, now))
        assertEquals(day(3, 15, 2027).atTime(6, 30), AlarmSchedule.next(monday.copy(skip = day(3, 8, 2027)), now))
    }

    @Test fun aPauseConcernsOnlyItsOwnAlarm() {
        val paused = daily.copy(pause = AlarmPause(day(12, 24), day(1, 9, 2027)))
        val setLater = daily.copy(id = "b", hour = 9)
        assertEquals("b", AlarmSchedule.next(listOf(paused, setLater), now)?.first?.id)
    }

    @Test fun aPauseIsForgottenAfterItsLastDay() {
        val paused = daily.copy(pause = AlarmPause(day(12, 24), day(12, 28)))
        assertEquals(paused, AlarmSchedule.settle(paused, day(12, 28).atTime(23, 59)))
        assertNull(AlarmSchedule.settle(paused, day(12, 29).atTime(0, 0)).pause)
        assertNull(AlarmSchedule.settle(paused.copy(days = emptySet()), now).pause)
    }

    @Test fun pausedUntilNamesTheLatestPauseThatIsOn() {
        val today = now.toLocalDate()
        val short = daily.copy(pause = AlarmPause(today, day(12, 26)))
        val long = daily.copy(id = "b", pause = AlarmPause(null, day(12, 30)))
        val later = daily.copy(id = "c", pause = AlarmPause(day(12, 25), day(12, 31)))
        assertEquals(day(12, 30), AlarmSchedule.pausedUntil(listOf(daily, short, long, later), today))
        assertNull(AlarmSchedule.pausedUntil(listOf(daily, later, long.copy(enabled = false)), today))
    }

    @Test fun pauseAsJson() {
        for (pause in listOf(AlarmPause(day(12, 26), day(12, 28)), AlarmPause(null, day(12, 28)))) {
            val alarm = daily.copy(pause = pause)
            assertEquals(listOf(alarm), AlarmJson.decodeList(AlarmJson.encode(listOf(alarm))))
        }
        val paused = daily.copy(pause = AlarmPause(null, day(12, 28)))
        assertNull(AlarmJson.merge(paused, json("""{"id":"a","pause":null}""")).alarm!!.pause)
        assertEquals(paused.pause, AlarmJson.merge(paused, json("""{"id":"a","name":"x"}""")).alarm!!.pause)
    }

    @Test fun badPausesAndDatesAreReportedAndChangeNothing() {
        val bad = listOf(
            """"pause":{"from":"2026-12-28","until":"2026-12-26"}""", """"pause":{"from":"2026-12-28"}""", """"pause":"2026-12-28"""",
            """"pause":{"from":7,"until":"2026-12-28"}""", """"pause":true""", """"pause":{"form":"2026-12-26","until":"2026-12-28"}""", """"pause":{"until":"+999999999-12-31"}""",
            """"date":"+999999999-12-31"""", """"skip":"+999999999-12-31"""",
        )
        for (field in bad) {
            val result = AlarmJson.merge(daily, json("""{"id":"a",$field}"""))
            assertEquals(field, daily, result.alarm)
            assertEquals(field, 1, result.errors.size)
        }
    }

    @Test fun mergeRejectsBadIdAndMissingTime() {
        assertNull(AlarmJson.merge(null, json("""{"id":"Bad Id","time":"06:30"}""")).alarm)
        assertNull(AlarmJson.merge(null, json("""{"id":"a"}""")).alarm)
        assertNull(AlarmJson.merge(null, json("""{"id":"a","time":"25:00"}""")).alarm)
    }
}
