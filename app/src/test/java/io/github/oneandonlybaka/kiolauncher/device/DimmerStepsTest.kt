// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Settings
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dimmer's steps with a clock and a display that the test moves: what it sets, when, and what it leaves alone. */
class DimmerStepsTest {
    /** A display that is at the brightness it was asked for at once, and keeps what it was asked. */
    private class Panel(brightness: Int) : Dimmable {
        override val state = MutableStateFlow(DisplayState(on = true, brightness = brightness))
        override var canSetBrightness = true
        override var fading = false
        val asked = ArrayList<Pair<Int, Double>>()

        override fun setBrightness(percent: Int, transitionSeconds: Double): Boolean {
            if (!canSetBrightness) return false
            asked += percent to transitionSeconds
            state.value = state.value.copy(brightness = percent)
            return true
        }

        /** Somebody at the tablet or Home Assistant sets it. */
        fun byHand(percent: Int) {
            state.value = state.value.copy(brightness = percent)
        }
    }

    private val noSettings = Settings(object : DataStore<Preferences> {
        override val data: Flow<Preferences> = emptyFlow()
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = error("not stored here")
    })

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val panel = Panel(80)
    private val inFront = MutableStateFlow(true)
    private var uptime = 1_000_000L
    private var time = LocalTime.NOON
    private var light: Float? = null
    private var paused = false
    private var kept: Int? = null
    private val dimmer = Dimmer(
        noSettings, panel, inFront, scope,
        paused = { paused }, remember = { kept = it }, remembered = { kept }, clock = { time }, lux = { light }, uptime = { uptime },
    )

    private val idle = Config(idleDimSeconds = 60, idleDimBrightness = 10)
    private val nightly = Config(nightSchedule = true, nightStart = "22:00", nightEnd = "06:30", nightBrightness = 5)

    @After
    fun end() = scope.cancel()

    private fun stepAt(config: Config, milliseconds: Long) {
        uptime = 1_000_000L + milliseconds
        dimmer.step(config)
    }

    private fun stepAt(config: Config, hour: Int, minute: Int, second: Int = 0) {
        time = LocalTime.of(hour, minute, second)
        dimmer.step(config)
    }

    private fun touchAt(milliseconds: Long) {
        uptime = 1_000_000L + milliseconds
        dimmer.touched()
    }

    private companion object {
        const val FADE = 1.5
        const val RESTORE = 0.3
        const val FOLLOW = 1.0
    }

    // --- Without a touch

    @Test
    fun itDimsAtTheSecondTheTimeWithoutATouchIsOver() {
        stepAt(idle, 0)
        stepAt(idle, 59_999)
        assertEquals(emptyList<Any>(), panel.asked)
        assertNull(kept)
        stepAt(idle, 60_000)
        assertEquals(listOf(10 to FADE), panel.asked)
        assertEquals(80, kept)
        // Once is enough, however long nobody comes.
        for (later in listOf(60_500L, 3_600_000L, Long.MAX_VALUE / 2)) stepAt(idle, later)
        assertEquals(listOf(10 to FADE), panel.asked)
    }

    @Test
    fun aTouchBringsBackWhatWasSetAndTheTimeStartsAnew() {
        stepAt(idle, 60_000)
        touchAt(100_000)
        stepAt(idle, 100_000)
        assertEquals(listOf(10 to FADE, 80 to RESTORE), panel.asked)
        assertNull(kept)
        stepAt(idle, 159_999)
        assertEquals(2, panel.asked.size)
        stepAt(idle, 160_000)
        assertEquals(10 to FADE, panel.asked.last())
        assertEquals(80, kept)
    }

    @Test
    fun withoutATimeItNeverDims() {
        for (seconds in listOf(0, -1, Int.MIN_VALUE)) {
            for (at in listOf(0L, 1L, 86_400_000L, Long.MAX_VALUE / 2)) stepAt(idle.copy(idleDimSeconds = seconds), at)
        }
        // The longest time there can be is not over after a year, and does not run over into one that is.
        stepAt(idle.copy(idleDimSeconds = Int.MAX_VALUE), 365L * 86_400_000L)
        assertEquals(emptyList<Any>(), panel.asked)
    }

    @Test
    fun itOnlyEverLowers() {
        for (level in listOf(80, 81, 100, 1_000)) stepAt(idle.copy(idleDimBrightness = level), 60_000)
        assertEquals(emptyList<Any>(), panel.asked)
        stepAt(idle.copy(idleDimBrightness = 79), 60_000)
        assertEquals(listOf(79 to FADE), panel.asked)
        // The level is raised to where the display was: that is no lowering any more.
        stepAt(idle.copy(idleDimBrightness = 80), 60_500)
        assertEquals(listOf(79 to FADE, 80 to RESTORE), panel.asked)
        assertNull(kept)
    }

    @Test
    fun aLevelChangedWhileDimmedIsFollowed() {
        stepAt(idle, 60_000)
        stepAt(idle.copy(idleDimBrightness = 3), 60_500)
        stepAt(idle.copy(idleDimBrightness = 20), 61_000)
        assertEquals(listOf(10 to FADE, 3 to FADE, 20 to FADE), panel.asked)
        // What to go back to is still what was there before the first lowering.
        assertEquals(80, kept)
        touchAt(62_000)
        stepAt(idle, 62_000)
        assertEquals(80 to RESTORE, panel.asked.last())
    }

    @Test
    fun onlyTheLauncherInFrontCountsTheTime() {
        inFront.value = false
        stepAt(idle, 600_000)
        assertEquals(emptyList<Any>(), panel.asked)
        inFront.value = true
        stepAt(idle, 600_500)
        assertEquals(listOf(10 to FADE), panel.asked)
        // Another app comes to the front: its touches are not seen, so it gets the brightness back.
        inFront.value = false
        stepAt(idle, 601_000)
        assertEquals(listOf(10 to FADE, 80 to RESTORE), panel.asked)
    }

    // --- At night

    @Test
    fun nightBeginsAndEndsOnTheMinute() {
        stepAt(nightly, 21, 59, 59)
        assertFalse(dimmer.night.value)
        assertEquals(emptyList<Any>(), panel.asked)
        stepAt(nightly, 22, 0)
        assertTrue(dimmer.night.value)
        assertEquals(listOf(5 to FADE), panel.asked)
        assertEquals(80, kept)
        for ((hour, minute) in listOf(23 to 59, 0 to 0, 3 to 0, 6 to 29)) stepAt(nightly, hour, minute, 59)
        assertTrue(dimmer.night.value)
        assertEquals(1, panel.asked.size)
        stepAt(nightly, 6, 30)
        assertFalse(dimmer.night.value)
        assertEquals(listOf(5 to FADE, 80 to RESTORE), panel.asked)
        assertNull(kept)
    }

    @Test
    fun aNightThatIsBrighterThanTheDisplayChangesOnlyTheClock() {
        stepAt(nightly.copy(nightBrightness = 80), 23, 0)
        stepAt(nightly.copy(nightBrightness = 100), 23, 1)
        assertTrue(dimmer.night.value)
        assertEquals(emptyList<Any>(), panel.asked)
    }

    @Test
    fun ofNightAndIdlenessTheDarkerOneCounts() {
        val both = nightly.copy(idleDimSeconds = 60, idleDimBrightness = 10)
        stepAt(both, 23, 0)
        stepAt(both, 60_000)
        assertEquals(listOf(5 to FADE), panel.asked)
        // The night ends while nobody is there: up to the idle level, not all the way.
        stepAt(both, 6, 30)
        assertEquals(listOf(5 to FADE, 10 to FADE), panel.asked)
        assertEquals(80, kept)
        touchAt(70_000)
        stepAt(both, 70_000)
        assertEquals(80 to RESTORE, panel.asked.last())
    }

    @Test
    fun aTouchAtNightLeavesTheNightBrightness() {
        val both = nightly.copy(nightBrightness = 10, idleDimSeconds = 60, idleDimBrightness = 3)
        stepAt(both, 23, 0)
        stepAt(both, 60_000)
        assertEquals(listOf(10 to FADE, 3 to FADE), panel.asked)
        touchAt(61_000)
        stepAt(both, 61_000)
        assertEquals(10 to FADE, panel.asked.last())
        assertEquals(80, kept)
        stepAt(both, 7, 0)
        assertEquals(80 to RESTORE, panel.asked.last())
    }

    @Test
    fun nightByHandHoldsUntilTheScheduleNextSwitches() {
        // Without a schedule it holds for good.
        val unscheduled = nightly.copy(nightSchedule = false)
        dimmer.setNight(true)
        assertTrue(dimmer.night.value)
        for (hour in listOf(12, 22, 3, 7)) stepAt(unscheduled, hour, 0)
        assertTrue(dimmer.night.value)
        assertEquals(listOf(5 to FADE), panel.asked)
        dimmer.setNight(false)
        stepAt(unscheduled, 23, 0)
        assertFalse(dimmer.night.value)
        assertEquals(80 to RESTORE, panel.asked.last())
    }

    @Test
    fun nightSwitchedOffByHandComesBackTheNextEvening() {
        stepAt(nightly, 23, 0)
        dimmer.setNight(false)
        stepAt(nightly, 23, 1)
        assertFalse(dimmer.night.value)
        assertEquals(listOf(5 to FADE, 80 to RESTORE), panel.asked)
        stepAt(nightly, 6, 29)
        stepAt(nightly, 6, 30)
        stepAt(nightly, 21, 59)
        assertFalse(dimmer.night.value)
        stepAt(nightly, 22, 0)
        assertTrue(dimmer.night.value)
        assertEquals(5 to FADE, panel.asked.last())
    }

    @Test
    fun nightSwitchedOnByDayGoesOnIntoTheNightAndEndsWithIt() {
        stepAt(nightly, 15, 0)
        dimmer.setNight(true)
        stepAt(nightly, 15, 1)
        stepAt(nightly, 22, 0)
        stepAt(nightly, 3, 0)
        assertTrue(dimmer.night.value)
        assertEquals(listOf(5 to FADE), panel.asked)
        stepAt(nightly, 6, 30)
        assertFalse(dimmer.night.value)
    }

    // --- Somebody else at the brightness

    @Test
    fun aBrightnessSetWhileDimmedStaysUntilIdlenessOrNightChange() {
        stepAt(idle, 60_000)
        panel.byHand(40)
        for (later in listOf(60_500L, 61_000L, 600_000L)) stepAt(idle, later)
        assertEquals(listOf(10 to FADE), panel.asked)
        assertNull(kept)
        // The touch ends the idleness; there is nothing to give back any more.
        touchAt(700_000)
        stepAt(idle, 700_000)
        assertEquals(listOf(10 to FADE), panel.asked)
        assertEquals(40, panel.state.value.brightness)
        // From then on that is the brightness to come back to.
        stepAt(idle, 760_000)
        assertEquals(10 to FADE, panel.asked.last())
        assertEquals(40, kept)
        touchAt(770_000)
        stepAt(idle, 770_000)
        assertEquals(40 to RESTORE, panel.asked.last())
    }

    @Test
    fun aBrightnessOnItsWayIsNotTakenForOneSetByHand() {
        stepAt(idle, 60_000)
        panel.fading = true
        panel.byHand(45)
        stepAt(idle, 60_500)
        panel.byHand(10)
        panel.fading = false
        stepAt(idle, 61_500)
        assertEquals(80, kept)
        touchAt(62_000)
        stepAt(idle, 62_000)
        assertEquals(listOf(10 to FADE, 80 to RESTORE), panel.asked)
    }

    @Test
    fun itKeepsItsHandsOffWhilePausedOrDarkOrNotAllowed() {
        paused = true
        stepAt(idle, 60_000)
        paused = false
        panel.state.value = DisplayState(on = false, brightness = 80)
        stepAt(idle, 60_500)
        panel.state.value = DisplayState(on = true, brightness = 80)
        panel.canSetBrightness = false
        stepAt(idle, 61_000)
        assertEquals(emptyList<Any>(), panel.asked)
        assertNull(kept)
        // The night is told all the same: the clock follows it without the brightness.
        stepAt(nightly, 23, 0)
        assertTrue(dimmer.night.value)
        panel.canSetBrightness = true
        stepAt(idle, 61_500)
        assertEquals(listOf(10 to FADE), panel.asked)
    }

    // --- With the light in the room

    @Test
    fun theBrightnessFollowsTheLightInStepsWorthIt() {
        val following = Config(autoBrightness = true, autoBrightnessMin = 5, autoBrightnessMax = 100)
        fun level(lux: Float) = AutoBrightness.percent(lux, 5, 100)
        light = 1_000f
        stepAt(following, 0)
        assertEquals(listOf(100 to FOLLOW), panel.asked)
        light = 900f
        stepAt(following, 500)
        assertEquals("less than a step", 1, panel.asked.size)
        light = 100f
        stepAt(following, 1_000)
        assertEquals(level(100f) to FOLLOW, panel.asked.last())
        // Set by hand, it stays until the light is about twice or half as bright.
        panel.byHand(50)
        for (lux in listOf(100f, 150f, 60f)) {
            light = lux
            stepAt(following, 1_500)
        }
        assertEquals(2, panel.asked.size)
        light = 250f
        stepAt(following, 2_000)
        assertEquals(level(250f) to FOLLOW, panel.asked.last())
        // Without a sensor value nothing is set.
        light = null
        stepAt(following, 2_500)
        assertEquals(3, panel.asked.size)
    }

    @Test
    fun whileDimmedTheBrightnessToComeBackToFollowsTheLight() {
        val following = idle.copy(autoBrightness = true, autoBrightnessMin = 5, autoBrightnessMax = 100)
        light = 1_000f
        stepAt(following, 0)
        stepAt(following, 60_000)
        assertEquals(listOf(100 to FOLLOW, 10 to FADE), panel.asked)
        assertEquals(100, kept)
        light = 100f
        stepAt(following, 60_500)
        val evening = AutoBrightness.percent(100f, 5, 100)
        assertEquals(evening, kept)
        assertEquals(2, panel.asked.size)
        touchAt(61_000)
        stepAt(following, 61_000)
        assertEquals(evening to RESTORE, panel.asked.last())
        stepAt(following, 61_500)
        assertEquals(3, panel.asked.size)
    }

    @Test
    fun aRoomDarkerThanTheIdleLevelEndsTheDimming() {
        val following = idle.copy(autoBrightness = true, autoBrightnessMin = 5, autoBrightnessMax = 100)
        light = 1_000f
        stepAt(following, 0)
        stepAt(following, 60_000)
        light = 0f
        stepAt(following, 60_500)
        assertEquals(5 to RESTORE, panel.asked.last())
        assertNull(kept)
        stepAt(following, 61_000)
        assertEquals(3, panel.asked.size)
    }

    // --- After a restart

    @Test
    fun whatWasKeptBeforeARestartIsGivenBackOnce() {
        kept = 70
        dimmer.start()
        assertEquals(70 to 0.0, panel.asked.first())
        assertNull(kept)
    }

    @Test
    fun nothingKeptLeavesTheBrightnessAlone() {
        dimmer.start()
        assertEquals(emptyList<Any>(), panel.asked)
    }
}
