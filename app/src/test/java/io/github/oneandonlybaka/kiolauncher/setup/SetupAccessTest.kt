// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupAccessTest {
    @Test
    fun aCodeMayBeTriedSoOftenAndNoMore() {
        val tries = CodeTries(5)
        repeat(4) { assertTrue(tries.begin()) }
        assertFalse(tries.used)
        assertTrue(tries.begin())
        assertTrue(tries.used)
        // From here on not even the right code is looked at.
        repeat(3) { assertFalse(tries.begin()) }
        assertTrue(tries.used)
    }

    @Test
    fun theRightCodeGivesAllTriesBack() {
        val tries = CodeTries(5)
        repeat(4) { tries.begin() }
        tries.reset()
        repeat(5) { assertTrue(tries.begin()) }
        assertFalse(tries.begin())
    }

    @Test
    fun triesThatArriveTogetherAreNotMoreThanOneAfterTheOther() {
        val tries = CodeTries(5)
        val looked = AtomicInteger()
        val start = CountDownLatch(1)
        val guessing = List(16) {
            thread {
                start.await()
                repeat(50) { if (tries.begin()) looked.incrementAndGet() }
            }
        }
        start.countDown()
        guessing.forEach { it.join() }
        assertEquals(5, looked.get())
        assertTrue(tries.used)
    }

    private fun post(vararg headers: Pair<String, String>) = HttpRequest("POST", "/login", headers.toMap(), ByteArray(0))

    @Test
    fun aFormIsTakenFromThePageItself() {
        assertTrue(sameOrigin(post("origin" to "https://192.0.2.7:8765", "host" to "192.0.2.7:8765")))
        assertTrue(sameOrigin(post("origin" to "https://Tablet.example:8765", "host" to "tablet.example:8765")))
        // Browsers that name no origin send the session only to forms of the page itself (SameSite).
        assertTrue(sameOrigin(post("host" to "192.0.2.7:8765")))
    }

    @Test
    fun aFormFromElsewhereIsRefused() {
        val host = "host" to "192.0.2.7:8765"
        for (origin in listOf(
            "https://elsewhere.example", "https://192.0.2.7", "https://192.0.2.7:8766", "http://192.0.2.7:8765", "HTTPS://192.0.2.7:8765",
            "https://192.0.2.7:8765.elsewhere.example", "https://elsewhere.example@192.0.2.7:8765", "//192.0.2.7:8765",
            "192.0.2.7:8765", "null", "", "https://", "not an address", "https://192.0.2.7:8765, https://elsewhere.example",
        )) assertFalse(origin, sameOrigin(post("origin" to origin, host)))
        assertFalse(sameOrigin(post("origin" to "https://192.0.2.7:8765")))
        assertFalse(sameOrigin(post("origin" to "https://192.0.2.7:8765", "host" to "")))
    }
}
