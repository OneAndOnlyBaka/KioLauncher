// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReturnTest {
    @Test
    fun theHomeAppComesBackWhereItWasInFront() {
        assertTrue(HomeReturn.returns(wasInFront = true, wasSeen = false, isHome = true))
    }

    @Test
    fun nothingIsPushedAside() {
        // Another app was in front, the launcher has been there already, or another home app was chosen.
        assertFalse(HomeReturn.returns(wasInFront = false, wasSeen = false, isHome = true))
        assertFalse(HomeReturn.returns(wasInFront = true, wasSeen = true, isHome = true))
        assertFalse(HomeReturn.returns(wasInFront = true, wasSeen = false, isHome = false))
    }
}
