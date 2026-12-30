// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReturnTest {
    @Test
    fun theHomeAppComesBackWhereItWasInFront() {
        assertTrue(HomeReturn.returns(wasInFront = true, inFront = false, isHome = true))
    }

    @Test
    fun nothingIsPushedAside() {
        // Another app was in front, the launcher is there already, or another home app was chosen.
        assertFalse(HomeReturn.returns(wasInFront = false, inFront = false, isHome = true))
        assertFalse(HomeReturn.returns(wasInFront = true, inFront = true, isHome = true))
        assertFalse(HomeReturn.returns(wasInFront = true, inFront = false, isHome = false))
    }
}
