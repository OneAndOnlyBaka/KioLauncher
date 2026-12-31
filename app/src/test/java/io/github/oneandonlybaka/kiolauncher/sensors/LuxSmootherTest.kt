// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LuxSmootherTest {
    @Test
    fun nothingBeforeTheFirstReport() {
        assertNull(LuxSmoother().value(0))
    }

    @Test
    fun firstReportCountsAtOnce() {
        val smoother = LuxSmoother()
        smoother.report(300f, 1000)
        assertEquals(300f, smoother.value(1000)!!, 0.01f)
    }

    @Test
    fun oneStepIsTakenInFullEvenWithoutFurtherReports() {
        val smoother = LuxSmoother()
        smoother.report(5000f, 0)
        smoother.report(30f, 10_000)
        assertTrue(smoother.value(10_100)!! > 3000f)
        // Getting darker settles within seconds, too.
        assertEquals(30f, smoother.value(16_000)!!, 6f)
        assertEquals(30f, smoother.value(25_000)!!, 1f)
    }

    @Test
    fun aFlickerHardlyShows() {
        val smoother = LuxSmoother()
        smoother.report(100f, 0)
        smoother.report(1000f, 10_000)
        smoother.report(100f, 10_100)
        assertTrue(smoother.value(10_100)!! < 200f)
        assertEquals(100f, smoother.value(20_000)!!, 1f)
    }

    @Test
    fun aSensorThatOnlyEverReportsDarknessIsNotBelieved() {
        val smoother = LuxSmoother()
        smoother.report(0f, 0)
        smoother.report(0f, 60_000)
        assertNull(smoother.value(120_000))
        smoother.report(40f, 130_000)
        smoother.report(0f, 140_000)
        // It has seen light: now darkness is darkness.
        assertEquals(0f, smoother.value(200_000)!!, 0.1f)
    }

    @Test
    fun aReportThatIsNoNumberIsPassedOver() {
        for (broken in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val smoother = LuxSmoother()
            smoother.report(100f, 0)
            smoother.report(broken, 10_000)
            assertEquals(broken.toString(), 100f, smoother.value(20_000)!!, 0.01f)
            // And what comes after it counts as before.
            smoother.report(400f, 30_000)
            assertEquals(broken.toString(), 400f, smoother.value(3_000_000)!!, 0.5f)
        }
    }

    @Test
    fun aSensorThatBeginsWithNoNumberHasNoValue() {
        val smoother = LuxSmoother()
        smoother.report(Float.NaN, 0)
        assertNull(smoother.value(5_000))
        smoother.report(50f, 6_000)
        assertEquals(50f, smoother.value(6_000)!!, 0.01f)
    }

    @Test
    fun aSpikeOfAMomentLeavesLittleBehind() {
        val smoother = LuxSmoother()
        smoother.report(100f, 0)
        smoother.report(100_000f, 60_000)
        smoother.report(100f, 60_020)
        val after = smoother.value(60_020)!!
        assertTrue("$after lx", after in 100f..120f)
        assertEquals(100f, smoother.value(120_000)!!, 0.1f)
    }

    @Test
    fun darknessAndValuesBelowItAreNothing() {
        val smoother = LuxSmoother()
        smoother.report(10f, 0)
        smoother.report(-40f, 1)
        assertEquals(0f, smoother.value(1_000_000)!!, 0.001f)
    }

    @Test
    fun aClockThatRunsBackwardsDoesNotMakeItJump() {
        val smoother = LuxSmoother()
        smoother.report(10f, 100_000)
        smoother.report(1000f, 100_000)
        val now = smoother.value(100_000)!!
        assertEquals(now, smoother.value(0)!!, 0.001f)
        assertEquals(1000f, smoother.value(100_000_000)!!, 0.5f)
    }
}
