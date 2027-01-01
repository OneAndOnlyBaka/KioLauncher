// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Waits for the addresses this side can be reached at. The library says "complete" as well when it does not know the
 * tablet's network yet, and finds the addresses a moment later. Passed on without any, the other side has nowhere to
 * send to, and if it did the same there is no conversation.
 */
class Addresses {
    private val first = CompletableDeferred<Unit>()
    private val complete = CompletableDeferred<Unit>()

    fun onAddress() { first.complete(Unit) }
    fun onComplete() { complete.complete(Unit) }

    /** A relay that does not answer, or a tablet without a network, must not hold up what works without it. */
    suspend fun await(limitMs: Long) {
        withTimeoutOrNull(limitMs) {
            complete.await()
            if (!first.isCompleted) {
                first.await()
                // "Complete" does not come a second time; those of other networks follow at once.
                delay(SETTLE_MS)
            }
        }
    }

    companion object {
        const val SETTLE_MS = 100L
    }
}
