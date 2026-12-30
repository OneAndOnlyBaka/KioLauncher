// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeepShowingTest {
    private val troubles = ArrayList<Trouble>()

    /** How often is asked within ten minutes if each attempt ends with [failure]. */
    private fun attempts(failure: Exception): Int {
        var count = 0
        runTest {
            val job = launch {
                Pictures.keepShowing({ troubles += it }) {
                    count++
                    throw failure
                }
            }
            advanceTimeBy(600_000)
            assertTrue("still there, not ended", job.isActive)
            job.cancel()
        }
        return count
    }

    @Test
    fun `what may pass is tried again with growing pauses`() {
        // At once, after 2, 4, 8 and 16 seconds, then every 30.
        assertEquals(23, attempts(IOException("gone")))
        assertEquals(setOf(Trouble.NoPicture), troubles.toSet())
        assertEquals(23, attempts(Unusable("half a picture")))
    }

    @Test
    fun `nothing a camera sends ends the launcher`() {
        assertEquals(23, attempts(IllegalArgumentException("Unexpected char")))
        assertEquals(setOf(Trouble.NoPicture), troubles.toSet())
    }

    @Test
    fun `a refusal is not asked for twice`() {
        assertEquals(1, attempts(CameraRefuses()))
        assertEquals(1, attempts(NotAgain("answer 401")))
        assertEquals(1, attempts(HaException(HaFailure.BadToken)))
        assertEquals(listOf(Trouble.CameraRefuses, Trouble.Unusable, Trouble.NoAccess), troubles)
    }
}
