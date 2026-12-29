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

    @Test
    fun `a vacation that is over is not what the page starts with`() {
        val over = work.copy(pause = AlarmPause(today.minusDays(9), today.minusDays(1)))
        assertEquals(VacationDraft(today, today.plusDays(6), setOf("work")), VacationDraft.of(listOf(over, off), today))
        // Its last day is still part of it.
        val lastDay = work.copy(pause = AlarmPause(today.minusDays(9), today))
        assertEquals(VacationDraft(today, today, setOf("work")), VacationDraft.of(listOf(lastDay), today))
    }

    @Test
    fun `a vacation without a first day began today at the latest`() {
        val open = work.copy(pause = AlarmPause(null, today.plusDays(4)))
        val later = work.copy(id = "later", pause = AlarmPause(today.plusDays(2), today.plusDays(3)))
        assertEquals(VacationDraft(today, today.plusDays(4), setOf("work", "later")), VacationDraft.of(listOf(open, later), today))
    }

    @Test
    fun `an alarm that is off stays in the vacation it is in`() {
        val paused = off.copy(pause = AlarmPause(today, today.plusDays(2)))
        assertEquals(setOf("off"), VacationDraft.of(listOf(work, paused), today).selected)
    }

    @Test
    fun `without alarms there is a week and nothing chosen`() {
        assertEquals(VacationDraft(today, today.plusDays(6), emptySet()), VacationDraft.of(emptyList(), today))
        assertEquals(VacationDraft(today, today.plusDays(6), emptySet()), VacationDraft.of(listOf(off), today))
    }

    @Test
    fun `days move across the end of February and of the year, and an alarm is chosen or not`() {
        val leap = VacationDraft(LocalDate.of(2028, 2, 28), LocalDate.of(2028, 2, 28), emptySet())
        assertEquals(LocalDate.of(2028, 2, 29), leap.moveUntil(1).until)
        assertEquals(LocalDate.of(2028, 3, 1), leap.moveFrom(2, LocalDate.of(2028, 2, 1)).until)
        val newYear = VacationDraft(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31), emptySet()).moveFrom(1, today)
        assertEquals(LocalDate.of(2027, 1, 1), newYear.from)
        assertEquals(setOf("a"), leap.toggle("a").selected)
        assertEquals(emptySet<String>(), leap.toggle("a").toggle("a").selected)
        // The first day does not move into the past, however far back it is pushed.
        assertEquals(today, VacationDraft(today.plusDays(2), today.plusDays(5), emptySet()).moveFrom(-400, today).from)
        assertEquals(today.plusDays(5), VacationDraft(today.plusDays(2), today.plusDays(5), emptySet()).moveFrom(-400, today).until)
    }
}
