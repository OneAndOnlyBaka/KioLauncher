// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmPause
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmEditorTest {
    private val now = LocalDateTime.of(2026, 3, 6, 12, 0)
    private val today = now.toLocalDate()
    private val alarm = Alarm(id = "a", hour = 6, minute = 30)

    @Test
    fun aDateStillToComeIsKept() {
        val tomorrow = today.plusDays(1)
        assertEquals(tomorrow, alarm.copy(date = tomorrow).readyToSave(now).date)
        assertEquals(today, alarm.copy(hour = 18, date = today).readyToSave(now).date)
    }

    @Test
    fun aDateThatIsOverIsDropped() {
        assertNull(alarm.copy(date = today).readyToSave(now).date)
        assertNull(alarm.copy(date = today.minusDays(1)).readyToSave(now).date)
    }

    @Test
    fun aRepeatingAlarmHasNoDateButKeepsTheDayLeftOut() {
        val skip = LocalDate.of(2026, 3, 9)
        val saved = alarm.copy(days = setOf(DayOfWeek.MONDAY), date = today.plusDays(1), skip = skip).readyToSave(now)
        assertNull(saved.date)
        assertEquals(skip, saved.skip)
    }

    @Test
    fun onlyARepeatingAlarmKeepsItsPause() {
        val paused = alarm.copy(pause = AlarmPause(today, today.plusDays(5)))
        assertNull(paused.readyToSave(now).pause)
        assertEquals(paused.pause, paused.copy(days = setOf(DayOfWeek.MONDAY)).readyToSave(now).pause)
    }

    @Test
    fun aOneOffAlarmLeavesNoDayOut() {
        assertNull(alarm.copy(skip = today.plusDays(1)).readyToSave(now).skip)
    }
}
