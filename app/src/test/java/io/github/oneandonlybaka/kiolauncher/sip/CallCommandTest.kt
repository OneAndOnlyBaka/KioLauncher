// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallCommandTest {
    @Test
    fun startingAndAnsweringOverMqttNeedConsent() {
        val opensMicrophone = listOf(CallCommand.Answer, CallCommand.Dial("600"))
        val harmless = listOf(
            CallCommand.HangUp, CallCommand.Decline, CallCommand.Hold, CallCommand.Resume, CallCommand.Swap,
            CallCommand.Door(), CallCommand.Door("Garage"), CallCommand.Keys("#1"),
        )
        for (command in opensMicrophone) {
            assertEquals(false, CallCommand.allowedOverMqtt(command, callsAllowed = false))
            assertEquals(true, CallCommand.allowedOverMqtt(command, callsAllowed = true))
        }
        for (command in harmless) assertEquals(true, CallCommand.allowedOverMqtt(command, callsAllowed = false))
    }

    @Test
    fun readsWordsAndJson() {
        assertEquals(CallCommand.Answer, CallCommand.parse(" answer "))
        assertEquals(CallCommand.HangUp, CallCommand.parse("{\"command\":\"hangup\"}"))
        assertEquals(CallCommand.Door(), CallCommand.parse("door"))
        assertEquals(CallCommand.Decline, CallCommand.parse("decline"))
        assertEquals(CallCommand.Hold, CallCommand.parse("hold"))
        assertEquals(CallCommand.Resume, CallCommand.parse("resume"))
        assertEquals(CallCommand.Swap, CallCommand.parse(" Swap "))
        assertEquals(CallCommand.Swap, CallCommand.parse("{\"command\":\"swap\"}"))
        assertEquals(CallCommand.Door("Garage"), CallCommand.parse("{\"command\":\"door\",\"button\":\"Garage\"}"))
        assertEquals(CallCommand.Dial("600"), CallCommand.parse("{\"command\":\"dial\",\"number\":\" 600 \"}"))
        assertEquals(CallCommand.Keys("12#"), CallCommand.parse("{\"command\":\"keys\",\"keys\":\"12#\"}"))
    }

    @Test
    fun turnsAwayWhatIsNotACommand() {
        assertNull(CallCommand.parse(""))
        assertNull(CallCommand.parse("explode"))
        assertNull(CallCommand.parse("{\"command\":\"dial\"}"))
        assertNull(CallCommand.parse("{\"command\":\"dial\",\"number\":\"600@evil.example;x=1\"}"))
        assertNull(CallCommand.parse("{\"command\":\"keys\",\"keys\":\"12x\"}"))
        assertNull(CallCommand.parse("[1]"))
    }

    @Test
    fun readsDoorButtons() {
        assertEquals(
            listOf(DoorButton("Front door", "#1"), DoorButton("Light", "#3"), DoorButton("A=B", "*5#")),
            DoorButton.parse(listOf("Front door=#1", " Light = #3 ", "A=B=*5#", "no code=", "=#1", "Wrong=1x")),
        )
    }

    @Test
    fun readsTargetsAndDropsBrokenLines() {
        assertEquals(
            listOf(CallTarget("Front door", "door"), CallTarget("Café", "+4912345")),
            CallTarget.parse(listOf("Front door = door", "broken", "Café=+4912345", "=5", "X=a b")),
        )
    }
}
