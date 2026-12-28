// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import io.github.oneandonlybaka.kiolauncher.device.AppNotifications.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNotificationsTest {
    @Test
    fun countsMessagesButNotTheirGroupHeadingNorRunningThings() {
        val seen = listOf(
            Seen("chat", ongoing = false, summary = true),
            Seen("chat", ongoing = false, summary = false),
            Seen("chat", ongoing = false, summary = false),
            Seen("player", ongoing = true, summary = false),
            Seen("mail", ongoing = false, summary = true),
            Seen("me", ongoing = false, summary = false),
        )
        assertEquals(mapOf("chat" to 2, "mail" to 1), AppNotifications.tally(seen, own = "me"))
    }

    @Test
    fun theLineNamesOnlyAppsThatAreAskedForInTheirOrder() {
        val counts = mapOf("mail" to 1, "chat" to 2, "other" to 5)
        assertEquals("Chat 2 · Mail 1", AppNotifications.line(counts, listOf("chat" to "Chat", "calc" to "Calc", "mail" to "Mail")))
        assertNull(AppNotifications.line(counts, listOf("calc" to "Calc")))
        assertNull(AppNotifications.line(emptyMap(), listOf("chat" to "Chat")))
    }
}
