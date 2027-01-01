// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddressesTest {
    private val addresses = Addresses()

    @Test
    fun `goes on at once when everything is there`() = runTest {
        addresses.onAddress()
        addresses.onComplete()
        addresses.await(3_000)
        assertEquals(0, currentTime)
    }

    @Test
    fun `complete without an address waits for the first one`() = runTest {
        addresses.onComplete()
        val waiting = launch { addresses.await(3_000) }
        advanceTimeBy(500)
        assertTrue(waiting.isActive)
        addresses.onAddress()
        waiting.join()
        assertEquals(500 + Addresses.SETTLE_MS, currentTime)
    }

    @Test
    fun `an address alone is not all of them`() = runTest {
        addresses.onAddress()
        val waiting = launch { addresses.await(3_000) }
        advanceTimeBy(500)
        assertTrue(waiting.isActive)
        addresses.onComplete()
        waiting.join()
        assertEquals(500, currentTime)
    }

    @Test
    fun `without a network it goes on after the limit`() = runTest {
        addresses.onComplete()
        addresses.await(3_000)
        assertEquals(3_000, currentTime)
    }
}
