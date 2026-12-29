// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmEndsTest {
    private val plain = Alarm("plain", hour = 6, minute = 30)
    private val insisting = Alarm("insisting", hour = 6, minute = 30, insist = true)
    private val other = Alarm("other", hour = 6, minute = 35)

    @Test
    fun `an alarm nobody answers gives up, and one that insists comes back twice before it does`() {
        assertEquals(AlarmEnd.GIVES_UP, AlarmEnds.unanswered(plain, returns = 0))
        assertEquals(AlarmEnd.COMES_BACK, AlarmEnds.unanswered(insisting, returns = 0))
        assertEquals(AlarmEnd.COMES_BACK, AlarmEnds.unanswered(insisting, returns = 1))
        assertEquals(AlarmEnd.GIVES_UP, AlarmEnds.unanswered(insisting, returns = 2))
        assertEquals(AlarmEnd.GIVES_UP, AlarmEnds.unanswered(insisting, returns = 3))
    }

    @Test
    fun `each end has the event Home Assistant knows it by`() {
        assertEquals("snoozed", AlarmEnd.COMES_BACK.event)
        assertEquals("dismissed", AlarmEnd.GIVES_UP.event)
    }

    @Test
    fun `the alarm that rings makes way for another that becomes due, with an end of its own`() {
        assertEquals(AlarmEnd.GIVES_UP, AlarmEnds.displaced(plain, other, returns = 0))
        assertEquals(AlarmEnd.COMES_BACK, AlarmEnds.displaced(insisting, other, returns = 0))
        // Not for ever, as when nobody answers.
        assertEquals(AlarmEnd.GIVES_UP, AlarmEnds.displaced(insisting, other, returns = 2))
    }

    @Test
    fun `nothing ends where nothing rings or the same alarm rings again`() {
        assertNull(AlarmEnds.displaced(null, other, returns = 0))
        assertNull(AlarmEnds.displaced(plain, plain, returns = 0))
        // Changed meanwhile, it is the same alarm still.
        assertNull(AlarmEnds.displaced(insisting, insisting.copy(hour = 7, name = "Later"), returns = 1))
    }
}
