// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmCommandTest {
    private val none = emptySet<String>()

    @Test
    fun `dismiss stops what rings and leaves the snoozed ones waiting`() {
        assertEquals(setOf("b"), AlarmEnds.dismissed(null, ringing = "b", snoozed = setOf("a")))
        assertEquals(setOf("b"), AlarmEnds.dismissed(null, ringing = "b", snoozed = none))
        // The one that rings may have a snooze of its own waiting: it is one alarm all the same.
        assertEquals(setOf("b"), AlarmEnds.dismissed(null, ringing = "b", snoozed = setOf("a", "b")))
    }

    @Test
    fun `dismiss ends every snooze when nothing rings, whichever alarm is next`() {
        assertEquals(setOf("a"), AlarmEnds.dismissed(null, ringing = null, snoozed = setOf("a")))
        assertEquals(setOf("a", "c"), AlarmEnds.dismissed(null, ringing = null, snoozed = setOf("a", "c")))
    }

    @Test
    fun `dismiss leaves alarms alone that have not rung`() {
        assertEquals(none, AlarmEnds.dismissed(null, ringing = null, snoozed = none))
        assertEquals(none, AlarmEnds.dismissed("b", ringing = null, snoozed = none))
        assertEquals(none, AlarmEnds.dismissed("b", ringing = "a", snoozed = setOf("c")))
    }

    @Test
    fun `dismiss with an id is for that alarm only, ringing or snoozed`() {
        assertEquals(setOf("a"), AlarmEnds.dismissed("a", ringing = "a", snoozed = setOf("c")))
        assertEquals(setOf("c"), AlarmEnds.dismissed("c", ringing = "a", snoozed = setOf("c", "d")))
        assertEquals(setOf("c"), AlarmEnds.dismissed("c", ringing = null, snoozed = setOf("c", "d")))
    }

    @Test
    fun `a command is a word, plain or in JSON, in any case`() {
        assertEquals(AlarmCommand.Snooze(null), AlarmCommand.parse("snooze"))
        assertEquals(AlarmCommand.Snooze(null), AlarmCommand.parse(" Snooze\n"))
        assertEquals(AlarmCommand.Snooze(null), AlarmCommand.parse("""{"command":"snooze"}"""))
        for (word in listOf("dismiss", "stop", "off", "DISMISS")) {
            assertEquals(word, AlarmCommand.Dismiss(null), AlarmCommand.parse(word))
            assertEquals(word, AlarmCommand.Dismiss(null), AlarmCommand.parse("""{"command":"$word"}"""))
        }
    }

    @Test
    fun `a command may name its alarm`() {
        assertEquals(AlarmCommand.Dismiss("weekdays"), AlarmCommand.parse("""{"command":"dismiss","id":"weekdays"}"""))
        assertEquals(AlarmCommand.Dismiss("alarm_1"), AlarmCommand.parse("""{"id":"alarm_1","command":"off"}"""))
        // A template that has nothing to say names none.
        assertEquals(AlarmCommand.Dismiss(null), AlarmCommand.parse("""{"command":"dismiss","id":null}"""))
        assertEquals(AlarmCommand.Snooze(null, 10), AlarmCommand.parse("""{"command":"snooze","minutes":10}"""))
        assertEquals(AlarmCommand.Snooze(null), AlarmCommand.parse("""{"command":"snooze","minutes":null}"""))
        for (wrong in listOf("0", "61", "-5", "2.5", "\"soon\"", "[10]")) {
            assertNull(wrong, AlarmCommand.parse("""{"command":"snooze","minutes":$wrong}"""))
        }
        assertEquals(AlarmCommand.Snooze("weekdays"), AlarmCommand.parse("""{"command":"snooze","id":"weekdays"}"""))
    }

    @Test
    fun `an id that cannot be one refuses the command instead of stopping another alarm`() {
        for (id in listOf("5", "\"\"", "\"Week Days\"", "[\"a\"]", "{}", "\"${"a".repeat(25)}\"")) {
            assertNull(id, AlarmCommand.parse("""{"command":"dismiss","id":$id}"""))
            assertNull(id, AlarmCommand.parse("""{"command":"snooze","id":$id}"""))
        }
    }

    @Test
    fun `what is no command is none`() {
        for (payload in listOf("", " ", "later", "{}", """{"command":"later"}""", """{"command":5}""", """{"cmd":"dismiss"}""", "[\"dismiss\"]", "{\"command\":\"dismiss\"")) {
            assertNull(payload, AlarmCommand.parse(payload))
        }
    }
}
