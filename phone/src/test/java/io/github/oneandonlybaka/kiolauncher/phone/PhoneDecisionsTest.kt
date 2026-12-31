// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import io.github.oneandonlybaka.kiolauncher.sip.CallPhase
import io.github.oneandonlybaka.kiolauncher.sip.PhoneRules
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import io.github.oneandonlybaka.kiolauncher.sip.PhoneWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.linphone.core.Call
import org.linphone.core.RegistrationState

/** Whom the telephone app serves, which callers it lets through, and what it dials. */
class PhoneDecisionsTest {
    private val launcher = PhoneWire.LAUNCHER

    @Test
    fun onlyTheLauncherSignedWithTheSameKeyIsServed() {
        assertTrue(isLauncher(own = false, sameKey = true, packages = arrayOf(launcher)))
        assertTrue(isLauncher(own = false, sameKey = true, packages = arrayOf("other.app", launcher)))
        // The launcher's name under another key: an app that only calls itself so.
        assertFalse(isLauncher(own = false, sameKey = false, packages = arrayOf(launcher)))
        // The same key under another name: not the launcher either.
        assertFalse(isLauncher(own = false, sameKey = true, packages = arrayOf("$launcher.debug")))
        assertFalse(isLauncher(own = false, sameKey = true, packages = arrayOf(PhoneWire.PACKAGE)))
        assertFalse(isLauncher(own = false, sameKey = true, packages = arrayOf(launcher.uppercase())))
        assertFalse(isLauncher(own = false, sameKey = true, packages = arrayOf(" $launcher")))
        assertFalse(isLauncher(own = false, sameKey = true, packages = emptyArray()))
        assertFalse(isLauncher(own = false, sameKey = true, packages = null))
        assertFalse(isLauncher(own = false, sameKey = false, packages = null))
    }

    @Test
    fun theTelephoneAppMaySpeakToItself() {
        assertTrue(isLauncher(own = true, sameKey = false, packages = null))
        assertTrue(isLauncher(own = true, sameKey = true, packages = arrayOf(PhoneWire.PACKAGE)))
    }

    @Test
    fun theNamesOfLauncherAndTelephoneAppBelongTogether() {
        assertEquals("$launcher.phone", PhoneWire.PACKAGE)
        assertTrue(PhoneWire.ACTION_BIND.startsWith(PhoneWire.PACKAGE + "."))
        assertTrue(PhoneWire.ACTION_SETUP.startsWith(PhoneWire.PACKAGE + "."))
        // What goes to the telephone app and what comes from it cannot be taken for each other.
        assertEquals(4, setOf(PhoneWire.HELLO, PhoneWire.LINE, PhoneWire.COMMAND, PhoneWire.STATE).size)
    }

    @Test
    fun theFirstCallerRingsAndOneMoreMayKnockDuringACall() {
        assertEquals(Arrival.Rings, arrival(front = null, hasSecond = false, errandRunning = false))
        assertEquals(Arrival.Knocks, arrival(front = CallPhase.Active, hasSecond = false, errandRunning = false))
    }

    @Test
    fun everyOtherCallerHearsBusy() {
        for (phase in listOf(CallPhase.Ringing, CallPhase.Dialing)) {
            for (second in listOf(false, true)) for (errand in listOf(false, true)) {
                assertEquals("$phase $second $errand", Arrival.Busy, arrival(phase, second, errand))
            }
        }
        // A second call is there already, or the call only sends a door code and ends by itself.
        assertEquals(Arrival.Busy, arrival(CallPhase.Active, hasSecond = true, errandRunning = false))
        assertEquals(Arrival.Busy, arrival(CallPhase.Active, hasSecond = false, errandRunning = true))
        assertEquals(Arrival.Busy, arrival(CallPhase.Active, hasSecond = true, errandRunning = true))
    }

    @Test
    fun aCallerIsShownByNameOrElseByNumber() {
        assertEquals("Front door" to "600", caller("600", "Front door"))
        assertEquals("600" to "600", caller("600", null))
        assertEquals("600" to "600", caller("600", ""))
        assertEquals("600" to "600", caller("600", " \t"))
        assertEquals("Front door" to "", caller(null, "Front door"))
    }

    @Test
    fun aWithheldNumberIsNoNumberAndNoName() {
        for (word in listOf("anonymous", "Anonymous", "ANONYMOUS")) {
            assertEquals(word, "" to "", caller(word, word))
            assertEquals(word, "" to "", caller(word, null))
            assertEquals(word, "600" to "600", caller("600", word))
            assertEquals(word, "Somebody" to "", caller(word, "Somebody"))
        }
        assertEquals("" to "", caller(null, null))
        assertEquals("" to "", caller("", ""))
        // Only the word itself: a name that merely contains it is a name.
        assertEquals("anonymous2" to "anonymous2", caller("anonymous2", null))
    }

    @Test
    fun onlyNumbersWithoutSignsThatLeadElsewhereAreDialled() {
        for (number in listOf("600", "+4930123456", "*21#", "**610", "#1", "door", "front-door_2.a", "azAZ09")) assertTrue(number, PhoneRules.dialable(number))
        // Only the letters and digits of ASCII: the launcher's rule, kept here too, as the app does not trust what it is handed.
        for (number in listOf("\u0666\u0660\u0660", "6\u0660\u0660", "\uFF16\uFF10\uFF10", "d\u043E\u043Er", "t\u00FCr", "6\u00B2", "o\u0308")) {
            assertFalse(number, PhoneRules.dialable(number))
        }
        for (number in listOf(
            "", " ", "6 00", "600@other.example", "600;transport=tcp", "sip:600", "600:5060", "600\r\nVia: x", "600\n", "<600>", "600?x=1", "600%40x",
            "1".repeat(65),
        )) assertFalse(number, PhoneRules.dialable(number))
        for (key in "0123456789*#ABCD") assertTrue("$key", PhoneRules.isKey(key))
        for (key in "abcd+ ,;pw\n") assertFalse("$key", PhoneRules.isKey(key))
    }

    @Test
    fun everyStateOfTheLineHasAWordOfItsOwn() {
        val states = listOf(PhoneStatus.Off, PhoneStatus.Connecting, PhoneStatus.Ready, PhoneStatus.Failed("why"), PhoneStatus.Missing)
        assertEquals(states.size, states.map { it.id }.toSet().size)
        assertEquals(CallPhase.entries.size, CallPhase.entries.map { it.id }.toSet().size)
    }

    @Test
    fun aCallThatWentOnUnreportedIsNoticed() {
        for (phase in CallPhase.entries) {
            for (over in listOf(Call.State.End, Call.State.Error, Call.State.Released)) assertTrue(missed(phase, over))
        }
        for (running in listOf(Call.State.Connected, Call.State.StreamsRunning)) {
            assertTrue(missed(CallPhase.Ringing, running))
            assertTrue(missed(CallPhase.Dialing, running))
            assertFalse(missed(CallPhase.Active, running))
        }
    }

    @Test
    fun aCallNobodyTookIsNotLetThrough() {
        assertTrue(takenByItself(CallPhase.Ringing, taken = false))
        assertFalse(takenByItself(CallPhase.Ringing, taken = true))
        // Dialled here, or running already and taken back from hold.
        assertFalse(takenByItself(CallPhase.Dialing, taken = false))
        assertFalse(takenByItself(CallPhase.Active, taken = false))
    }

    @Test
    fun aCallThatIsWhatItIsSaidToBeIsLeftAlone() {
        assertFalse(missed(CallPhase.Ringing, Call.State.IncomingReceived))
        assertFalse(missed(CallPhase.Dialing, Call.State.OutgoingRinging))
        for (held in listOf(Call.State.Pausing, Call.State.Paused, Call.State.PausedByRemote, Call.State.Resuming, Call.State.Updating)) {
            assertFalse(missed(CallPhase.Active, held))
        }
    }

    @Test
    fun anAccountIsWaitedForOnlyWhileTheTelephoneSystemMayKnowIt() {
        for (known in listOf(RegistrationState.Ok, RegistrationState.Progress, RegistrationState.Refreshing)) assertTrue(holdsOn(known))
        for (gone in listOf(RegistrationState.None, RegistrationState.Cleared, RegistrationState.Failed)) assertFalse(holdsOn(gone))
    }

    @Test
    fun theLauncherIsToldWhatTheAccountDoes() {
        val before = PhoneStatus.Ready
        assertEquals(PhoneStatus.Ready, statusOf(RegistrationState.Ok, "", PhoneStatus.Connecting))
        assertEquals(PhoneStatus.Connecting, statusOf(RegistrationState.Progress, "", before))
        assertEquals(PhoneStatus.Failed("Unauthorized"), statusOf(RegistrationState.Failed, "Unauthorized", before))
        assertEquals(before, statusOf(RegistrationState.Refreshing, "", before))
        assertEquals(PhoneStatus.Off, statusOf(RegistrationState.Cleared, "", before))
        assertEquals(PhoneStatus.Off, statusOf(RegistrationState.None, "", before))
    }

    @Test
    fun keysGoOnlyIntoTheCallTheyWerePressedIn() {
        assertTrue(meant("20", "20"))
        assertTrue(meant("", ""))
        assertFalse(meant("21", "20"))
        // Pressed while nobody was on the line: whoever came since does not hear them.
        assertFalse(meant("20", null))
        assertFalse(meant("", null))
    }
}
