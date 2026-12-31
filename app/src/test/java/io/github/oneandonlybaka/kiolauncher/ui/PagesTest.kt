// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomTarget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {
    private val target = Config(sipEnabled = true, sipTargets = listOf("Kitchen=610"))
    private val door = Config(sipEnabled = true, sipDoorNumber = "20")

    @Test
    fun `calling is offered with somebody to call`() {
        assertTrue(canCall(target, phoneInstalled = true))
        assertTrue(canCall(door, phoneInstalled = true))
        assertFalse(canCall(Config(sipEnabled = true), phoneInstalled = true))
        assertFalse(canCall(Config(sipEnabled = true, sipTargets = listOf("no number")), phoneInstalled = true))
    }

    @Test
    fun `calling is not offered while the telephone is off or its app is missing`() {
        assertFalse(canCall(target.copy(sipEnabled = false), phoneInstalled = true))
        assertFalse(canCall(target, phoneInstalled = false))
        assertFalse(canCall(door, phoneInstalled = false))
    }

    @Test
    fun `the intercom is offered with somebody to call and only while it may run`() {
        val rooms = listOf(IntercomTarget("kitchen", "Kitchen"))
        assertTrue(canRing(Config(intercomEnabled = true), rooms))
        assertFalse(canRing(Config(intercomEnabled = true), emptyList()))
        assertFalse(canRing(Config(), rooms))
        assertFalse(canRing(Config(intercomEnabled = true, signedOnly = false), rooms))
    }
}
