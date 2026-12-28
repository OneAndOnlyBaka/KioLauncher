// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForestSceneTest {
    private val figure = Figure(arrayOf(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f)), 0.2f)

    @Test
    fun aPartWalksStopsAndTurns() {
        val part = Part(figure, 2f, 0.25f).go(0.75f, 0.05f).stay(4f, head = -40f).go(0.25f, 0.1f)
        assertNull(part.at(1f))
        assertEquals(21f, part.end, 0.001f)
        val walking = part.at(7f)!!
        // the stage lies to the left of the clock: 0.2 less than written
        assertEquals(0.3f, walking.x, 0.001f)
        assertEquals(1, walking.facing)
        assertTrue(walking.gait > 0.9f)
        val standing = part.at(15.9f)!!
        assertEquals(0.55f, standing.x, 0.001f)
        assertEquals(1, standing.facing)
        assertEquals(0f, standing.gait, 0.001f)
        assertEquals(-40f, standing.head, 0.5f)
        assertEquals(0.5f, standing.way, 0.001f)
        val back = part.at(18f)!!
        assertEquals(-1, back.facing)
        assertTrue(back.way > 0.5f)
        assertNull(part.at(21f))
    }

    @Test
    fun turningOnTheSpotAndHopping() {
        val part = Part(figure, 0f, 0.5f).stay(1f, facing = -1).hop(1).stay(1f)
        assertEquals(-1, part.at(0.5f)!!.facing)
        assertTrue(part.at(1.22f)!!.lift > 0.2f)
        assertEquals(-1, part.at(2f)!!.facing)
        assertEquals(0f, part.at(2f)!!.lift, 0.001f)
    }

    @Test
    fun theWeatherReachesTheWood() {
        assertTrue(Sky.of("pouring").rain > Sky.of("rainy").rain)
        assertTrue(Sky.of("snowy-rainy").let { it.snow && it.rain > 0 })
        assertTrue(Sky.of("lightning-rainy").let { it.lightning && it.falling })
        assertTrue(Sky.of("windy").gale > 2f)
        assertTrue(Sky.of("clear-night").stars)
        assertTrue(Sky.of("fog").fog)
        assertFalse(Sky.of("cloudy").falling)
        assertEquals(Sky(), Sky.of(null))
        assertEquals(Sky(), Sky.of("something-new"))
    }

    @Test
    fun talesComeSeldomAndEveryAnimalSceneGetsItsTurn() {
        val animals = (1..17).map { "a$it" }
        val tales = listOf("t1", "t2", "t3", "t4")
        val (order, whole) = programme(animals, tales, 9) { 10f }
        assertEquals(40, order.size)
        assertEquals(400f, whole, 0.001f)
        assertEquals(tales, order.map { it.second }.filter { it.startsWith("t") })
        // nine animal scenes before every tale, and no animal scene twice before all have played
        assertEquals(listOf(9, 19, 29, 39), order.indices.filter { order[it].second.startsWith("t") })
        assertEquals(17, order.map { it.second }.filter { it.startsWith("a") }.take(17).toSet().size)
        assertEquals(listOf(0f, 10f, 20f), order.take(3).map { it.first })
    }

    @Test
    fun theStageKeepsItsEdgesAndItsDistances() {
        assertEquals(-0.18f, stage(-0.18f), 0.001f)
        assertEquals(1.18f, stage(1.18f), 0.001f)
        assertEquals(0.09f, stage(0.57f) - stage(0.48f), 0.001f)
        assertTrue(stage(0.2f) < stage(0.21f) && stage(0.75f) < stage(0.76f) && stage(0.19f) < stage(0.2f))
    }
}
