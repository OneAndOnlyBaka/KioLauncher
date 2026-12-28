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
}
