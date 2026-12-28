// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmPause
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class VacationDraftTest {
    private val today = LocalDate.of(2026, 3, 6)
    private val work = Alarm(id = "work", hour = 6, minute = 30, days = setOf(DayOfWeek.MONDAY))
    private val off = work.copy(id = "off", enabled = false)

    @Test
    fun startsWithAWeekAndTheAlarmsThatAreOn() {
        assertEquals(VacationDraft(today, today.plusDays(6), setOf("work")), VacationDraft.of(listOf(work, off), today))
    }

    @Test
    fun anAlarmSetDuringTheVacationStaysOutOfIt() {
        val paused = work.copy(pause = AlarmPause(today.minusDays(3), today.plusDays(2)))
        val draft = VacationDraft.of(listOf(work.copy(id = "new"), paused), today)
        assertEquals(VacationDraft(today, today.plusDays(2), setOf("work")), draft)
    }

    @Test
    fun differentPausesBecomeTheWholeStretch() {
        val early = work.copy(pause = AlarmPause(today.plusDays(1), today.plusDays(3)))
        val late = work.copy(id = "late", pause = AlarmPause(today.plusDays(2), today.plusDays(9)))
        assertEquals(VacationDraft(today.plusDays(1), today.plusDays(9), setOf("work", "late")), VacationDraft.of(listOf(late, early), today))
    }

    @Test
    fun theLastDayNeverComesBeforeTheFirst() {
        val draft = VacationDraft(today, today.plusDays(2), emptySet())
        assertEquals(today, draft.moveUntil(-7).until)
        assertEquals(today, draft.moveFrom(-1, today).from)
        val moved = draft.moveFrom(7, today)
        assertEquals(today.plusDays(7), moved.from)
        assertEquals(today.plusDays(7), moved.until)
    }
}
