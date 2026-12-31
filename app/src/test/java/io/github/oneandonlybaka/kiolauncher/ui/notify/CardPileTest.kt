// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.notify

import io.github.oneandonlybaka.kiolauncher.board.Gauge
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class CardPileTest {
    private fun message(buttons: Int, gauge: Gauge? = null) = NotifyMessage(
        id = "m", title = "Title", message = "Text", actions = List(buttons) { NotifyAction("$it", "Button") }, timeoutSeconds = 0, wake = false, gauge = gauge,
    )

    @Test
    fun `an ordinary tablet shows three with a row of buttons, two with two rows`() {
        assertEquals(3, CardPile.shown(List(5) { message(2) }, displayDp = 752))
        assertEquals(3, CardPile.shown(List(3) { message(2, Gauge.Percent(68)) }, displayDp = 752))
        assertEquals(2, CardPile.shown(List(3) { message(3, Gauge.Percent(68)) }, displayDp = 752))
        assertEquals(2, CardPile.shown(List(3) { message(4) }, displayDp = 752))
    }

    @Test
    fun `a low display shows one, however small it is`() {
        assertEquals(1, CardPile.shown(List(3) { message(0) }, displayDp = 360))
        assertEquals(1, CardPile.shown(List(3) { message(4) }, displayDp = 480))
        assertEquals(1, CardPile.shown(List(3) { message(4) }, displayDp = 600))
    }

    @Test
    fun `no message, no card, and never more than there are`() {
        assertEquals(0, CardPile.shown(emptyList(), displayDp = 752))
        assertEquals(1, CardPile.shown(listOf(message(2)), displayDp = 752))
    }
}
