// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.timer

import io.github.oneandonlybaka.kiolauncher.alarm.Wakeups
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The timers as a whole, in a time the test lets pass. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimerCenterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = TestScope()
    private val events = mutableListOf<String>()
    private var rung = 0
    private var wakeAt: Long? = null

    /** Added to the time that passes in [scope]. */
    private var offset = 1_800_000_000_000L
    private fun now() = offset + scope.currentTime
    private val file get() = File(folder.root, "timers.json")

    private fun center() = TimerCenter(
        file, scope,
        { slot, at, _ ->
            assertEquals(Wakeups.SLOT_TIMER, slot)
            wakeAt = at
        },
        { type, timer -> events += "$type ${timer.id}" }, { rung++ }, ::now,
    )

    private val center by lazy { center() }

    private fun pass(millis: Long) {
        scope.advanceTimeBy(millis)
        scope.runCurrent()
    }

    private fun ids() = center.timers.value.map { it.id }

    @Test
    fun `a timer runs out by itself, rings and falls silent after five minutes`() {
        center.set("tea", "Tea", 60_000)
        assertEquals(now() + 60_000, wakeAt)
        pass(59_000)
        assertEquals(0, rung)
        pass(1_100)
        assertEquals(1, rung)
        assertTrue(center.timers.value.single().ringing)
        pass(5 * 60_000)
        assertEquals(listOf("started tea", "finished tea", "stopped tea"), events)
        assertEquals(emptyList<String>(), ids())
        assertNull(wakeAt)
    }

    @Test
    fun `several run side by side and the first is waited for`() {
        val start = now()
        center.set("a", "", 120_000)
        center.set("b", "", 60_000)
        assertEquals(start + 60_000, wakeAt)
        pass(60_100)
        assertEquals("the other still has to be woken for", start + 120_000, wakeAt)
        center.stop("a")
        assertEquals("one that runs is not stopped", 2, center.timers.value.size)
        center.stop("b")
        assertEquals(listOf("a"), ids())
        pass(60_000)
        assertEquals(2, rung)
    }

    @Test
    fun `a held timer waits, however long, and goes on with what was left`() {
        center.set("a", "", 60_000)
        pass(20_000)
        center.pause("a")
        assertNull(wakeAt)
        pass(3_600_000)
        assertEquals(0, rung)
        center.resume("a")
        assertEquals(now() + 40_000, wakeAt)
        pass(40_100)
        assertEquals(1, rung)
    }

    @Test
    fun `added time puts the end off, and wakes a ringing timer up again`() {
        center.set("a", "", 60_000)
        center.add("a", 60_000)
        pass(60_100)
        assertEquals(0, rung)
        pass(60_000)
        assertEquals(1, rung)
        center.add("a", 30_000)
        assertEquals(now() + 30_000, wakeAt)
        pass(30_100)
        assertEquals(2, rung)
        repeat(100) { center.add("a", KioTimer.MAX_DURATION) }
        assertEquals(now() + KioTimer.MAX_DURATION, wakeAt)
    }

    @Test
    fun `commands reach the timer they name and no other`() {
        center.handle(TimerCommand.Set("a", "", 60_000))
        center.handle(TimerCommand.Set(null, "", 60_000))
        center.handle(TimerCommand.Set(null, "", 60_000))
        assertEquals(listOf("a", "timer_1", "timer_2"), ids())
        center.handle(TimerCommand.Pause("a"))
        center.handle(TimerCommand.Pause("none"))
        assertEquals(listOf("a"), center.timers.value.filter { it.paused }.map { it.id })
        center.handle(TimerCommand.Resume("a"))
        center.handle(TimerCommand.Add("a", 60_000))
        assertEquals(now() + 120_000, center.timers.value.first { it.id == "a" }.endsAt)
        center.handle(TimerCommand.Stop("a"))
        center.handle(TimerCommand.Cancel("a"))
        center.handle(TimerCommand.Cancel("a"))
        assertEquals(1, events.count { it == "cancelled a" })
        center.handle(TimerCommand.CancelAll)
        assertEquals(emptyList<String>(), ids())
        assertEquals("cancelled timer_2", events.last())
    }

    @Test
    fun `there are only so many, but a known one may start over`() {
        repeat(KioTimer.MAX_TIMERS) { assertEquals("timer_${it + 1}", center.set(null, "", 60_000)) }
        assertNull(center.set(null, "", 60_000))
        assertNull(center.set("more", "", 60_000))
        pass(30_000)
        assertEquals("timer_1", center.set("timer_1", "", 60_000))
        assertEquals(KioTimer.MAX_TIMERS, center.timers.value.size)
        pass(30_100)
        assertEquals(KioTimer.MAX_TIMERS - 1, rung)
    }

    @Test
    fun `timers outlast a restart, and one that ran out meanwhile rings`() {
        center.set("a", "Tea", 60_000)
        center.set("held", "", 60_000)
        center.pause("held")
        // Of the launcher that is gone nothing is left to wait for the end.
        offset += 90_000
        val again = center()
        again.start()
        assertEquals(1, rung)
        assertEquals(listOf(true, false), again.timers.value.sortedBy { it.id }.map { it.ringing })
        assertEquals("Tea", again.timers.value.first { it.id == "a" }.name)
    }

    @Test
    fun `one that ran out long before the restart is only reported`() {
        center.set("a", "", 60_000)
        offset += 3_600_000
        val again = center()
        again.start()
        assertEquals(0, rung)
        assertEquals("stopped a", events.last())
        assertEquals(emptyList<KioTimer>(), again.timers.value)
    }

    @Test
    fun `a damaged file is an empty list and not a crash`() {
        for (text in listOf("", "{", "[]", "[5]", """[{"id":"a"}]""")) {
            file.writeText(text)
            assertEquals(text, emptyList<KioTimer>(), center().also { it.start() }.timers.value)
        }
    }
}
