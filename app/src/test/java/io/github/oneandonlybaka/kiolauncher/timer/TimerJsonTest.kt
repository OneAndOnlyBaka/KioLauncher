// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerJsonTest {
    @Test fun setWithClockDuration() =
        assertEquals(TimerCommand.Set("pasta", "Pasta", 540_000), TimerJson.parseSet("""{"id":"pasta","name":"Pasta","duration":"00:09:00"}"""))

    @Test fun setWithSecondsAndNoId() = assertEquals(TimerCommand.Set(null, "", 90_000), TimerJson.parseSet("""{"duration":90}"""))

    @Test fun setWithMinutesSeconds() = assertEquals(150_000L, TimerJson.parseSet("""{"duration":"2:30"}""")?.duration)

    @Test fun setRejectsNonsense() {
        assertNull(TimerJson.parseSet("""{"duration":"soon"}"""))
        assertNull(TimerJson.parseSet("""{"duration":0}"""))
        assertNull(TimerJson.parseSet("""{"id":"Bad Id","duration":60}"""))
        assertNull(TimerJson.parseSet("""{"duration":"99:00:00"}"""))
        assertNull(TimerJson.parseSet("nope"))
    }

    @Test fun commands() {
        assertEquals(TimerCommand.Pause("a"), TimerJson.parseCommand("""{"command":"pause","id":"a"}"""))
        assertEquals(TimerCommand.Add("a", 60_000), TimerJson.parseCommand("""{"command":"add","id":"a","duration":"00:01:00"}"""))
        assertEquals(TimerCommand.CancelAll, TimerJson.parseCommand("""{"command":"cancel_all"}"""))
        assertNull(TimerJson.parseCommand("""{"command":"add","id":"a"}"""))
        assertNull(TimerJson.parseCommand("""{"command":"explode","id":"a"}"""))
    }

    @Test fun storeRoundTrip() {
        val timers = listOf(KioTimer("a", "A", 60_000, 1_000_000), KioTimer("b", "", 5_000, 0, pausedLeft = 3_000, ringing = false))
        assertEquals(timers, TimerJson.decodeStore(TimerJson.encodeStore(timers)))
    }

    @Test fun clockText() {
        assertEquals("9:00", TimerJson.clock(540_000))
        assertEquals("0:01", TimerJson.clock(1))
        assertEquals("1:02:03", TimerJson.clock(3_723_000))
    }
}
