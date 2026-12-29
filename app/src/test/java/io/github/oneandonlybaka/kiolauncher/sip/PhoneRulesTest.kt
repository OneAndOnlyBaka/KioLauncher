// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What may be dialled and sent as key tones, whoever asks for it. */
class PhoneRulesTest {
    private fun dial(number: String) = CallCommand.parse("""{"command":"dial","number":${kotlinx.serialization.json.JsonPrimitive(number)}}""")

    @Test
    fun numbersAsPeopleWriteThemCanBeDialled() {
        for (number in listOf("600", "+4930123456", "*21#", "**21*0301234#", "#31#600", "door", "front-door_2", "a.b", "0", "A", "1".repeat(64))) {
            assertTrue(number, PhoneRules.dialable(number))
            assertEquals(number, CallCommand.Dial(number), dial(number))
        }
    }

    @Test
    fun nothingThatWouldChangeWhereACallGoesCanBeDialled() {
        for (number in listOf(
            "", " ", "6 00", "600@other.example", "600;transport=tcp", "600?Replaces=x", "sip:600", "600:5060", "600>", "<600>", "\"600\"", "600,601",
            "600\r\nVia: SIP/2.0/UDP other.example", "600\n", "600\r", "600\t", "600\u0000", "600%0d%0a", "600&x=1", "600=1", "600/1", "600\\1", "(600)",
            "600\u2028", "600\u202E", "600\u00A0", "1".repeat(65), "x".repeat(100_000), "600'", "600`", "600|601", "~600", "600!", "600$", "{600}", "[600]",
        )) {
            assertFalse(number, PhoneRules.dialable(number))
            // Blanks around a number are taken off before it is looked at; within it they are not.
            if (number.isNotEmpty()) assertNull(number, dial("1${number}1"))
            if (!PhoneRules.dialable(number.trim())) assertNull(number, dial(number))
        }
    }

    @Test
    fun numbersAndNamesAreWrittenWithTheLettersAndDigitsOfAsciiOnly() {
        // What the documentation shows.
        for (number in listOf("**610", "+4930123456", "#1", "610", "azAZ09")) assertEquals(number, CallCommand.Dial(number), dial(number))
        // Letters and digits to Unicode, which a telephone system may read as other ones, or look like them: Arabic-Indic,
        // full-width, Cyrillic and Greek look-alikes, umlauts, superscripts, a combining mark.
        for (number in listOf("\u0666\u0660\u0660", "6\u0660\u0660", "\uFF16\uFF10\uFF10", "d\u043E\u043Er", "\u0391", "t\u00FCr", "stra\u00DFe", "6\u00B2", "\u216B", "o\u0308", "\u4E00")) {
            assertFalse(number, PhoneRules.dialable(number))
            assertNull(number, dial(number))
            assertEquals(number, emptyList<CallTarget>(), CallTarget.parse(listOf("Door=$number")))
        }
    }

    @Test
    fun aNumberIsOnlyTrimmedAtItsEnds() {
        assertEquals(CallCommand.Dial("600"), dial("\t 600 \n"))
        assertNull(dial(" 6\n00 "))
        // What is no text in the command is no number, except a number itself.
        assertEquals(CallCommand.Dial("600"), CallCommand.parse("""{"command":"dial","number":600}"""))
        assertNull(CallCommand.parse("""{"command":"dial","number":null}"""))
        assertNull(CallCommand.parse("""{"command":"dial","number":["600"]}"""))
        assertNull(CallCommand.parse("""{"command":"dial","number":{"a":"600"}}"""))
    }

    @Test
    fun onlyKeysOfTheKeypadAreKeys() {
        for (key in "0123456789*#ABCD") assertTrue("$key", PhoneRules.isKey(key))
        for (key in "abcdEe+-., \n\r\u0000٣１") assertFalse("$key", PhoneRules.isKey(key))
        fun keys(text: String) = CallCommand.parse("""{"command":"keys","keys":${kotlinx.serialization.json.JsonPrimitive(text)}}""")
        assertEquals(CallCommand.Keys("*1#A"), keys(" *1#A "))
        assertEquals(CallCommand.Keys("1".repeat(32)), keys("1".repeat(32)))
        for (bad in listOf("", " ", "1".repeat(33), "1 2", "1,2", "1p2", "1w2", "a", "1\n2", "1;2", "+1", "١")) assertNull(bad, keys(bad))
        assertNull(CallCommand.parse("""{"command":"keys"}"""))
        assertNull(CallCommand.parse("""{"command":"keys","keys":["1"]}"""))
    }

    @Test
    fun whatIsNoCommandIsNone() {
        for (payload in listOf(
            " ", "answer now", "answer\nhangup", "ANSWER!", "{", "{}", "{\"command\":null}", "{\"command\":5}", "{\"command\":[\"answer\"]}", "{\"command\":\"\"}",
            "{\"command\":\"dial\",\"number\":\"\"}", "{\"command\":\"call\",\"number\":\"600\"}", "{\"command\":\"answer\"", "\"answer\"", "[\"answer\"]",
            "{\"Command\":\"answer\"}", "null", "0", "x".repeat(1_000_000),
        )) assertNull(payload.take(40), CallCommand.parse(payload))
        assertEquals(CallCommand.Answer, CallCommand.parse("{\"command\":\" ANSWER \",\"number\":\"ignored\"}"))
        assertEquals(CallCommand.HangUp, CallCommand.parse("HANG_UP"))
        assertEquals(CallCommand.Door(), CallCommand.parse("{\"command\":\"door\",\"button\":\"  \"}"))
        assertEquals(CallCommand.Door(), CallCommand.parse("{\"command\":\"door\",\"button\":null}"))
    }

    @Test
    fun onlyWhatOpensTheMicrophoneNeedsConsent() {
        val all = listOf(
            CallCommand.Answer, CallCommand.HangUp, CallCommand.Decline, CallCommand.Hold, CallCommand.Resume, CallCommand.Swap,
            CallCommand.Door(), CallCommand.Door("x"), CallCommand.Dial("600"), CallCommand.Keys("1"),
        )
        for (command in all) assertTrue("$command", CallCommand.allowedOverMqtt(command, callsAllowed = true))
        assertEquals(listOf(CallCommand.Answer, CallCommand.Dial("600")), all.filterNot { CallCommand.allowedOverMqtt(it, callsAllowed = false) })
    }

    @Test
    fun linesOfTheSettingsThatAreBrokenAreDropped() {
        assertEquals(emptyList<CallTarget>(), CallTarget.parse(emptyList()))
        assertEquals(
            listOf(CallTarget("A", "1"), CallTarget("B", "+2"), CallTarget("A", "1")),
            CallTarget.parse(listOf("A=1", "", "=", "B = +2 ", "C=", "D=1=2", "E=1;2", "F=1@x", "G=1\r\nH=2", "A=1", "no number", " = 5", "I=${"1".repeat(65)}")),
        )
        assertEquals(emptyList<DoorButton>(), DoorButton.parse(emptyList()))
        assertEquals(
            listOf(DoorButton("Open", "ABCD"), DoorButton("x", "1".repeat(16))),
            DoorButton.parse(listOf("Open=abcd", "", "=", "=1", "Open=", "Open", "Open=1 2", "Open=1,2", "Open=+1", "x=${"1".repeat(16)}", "y=${"1".repeat(17)}", "Open=e")),
        )
    }
}
