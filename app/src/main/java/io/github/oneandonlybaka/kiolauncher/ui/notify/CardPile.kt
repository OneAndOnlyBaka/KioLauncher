// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.notify

import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage

/** How many messages are shown at once. */
internal object CardPile {
    private const val MOST = 3

    /** Where the display is lower than this, one card fills it. */
    private const val ONE_CARD_DP = 600

    /** The head line and the margins. */
    private const val TAKEN_DP = 130

    /** Cards may become a little smaller to fit, but not so small that nobody can read them from where one stands. */
    private const val SMALLEST = 0.8f

    // About what a card takes: its texts, a bar below them, and each row of two buttons.
    private const val TEXT_DP = 120
    private const val GAUGE_DP = 30
    private const val ROW_DP = 104

    fun shown(newestFirst: List<NotifyMessage>, displayDp: Int): Int {
        if (newestFirst.isEmpty()) return 0
        if (displayDp < ONE_CARD_DP) return 1
        var left = (displayDp - TAKEN_DP) / SMALLEST
        val fitting = newestFirst.take(MOST).takeWhile { message ->
            left -= height(message)
            left >= 0
        }
        return fitting.size.coerceAtLeast(1)
    }

    private fun height(message: NotifyMessage) =
        TEXT_DP + (if (message.gauge == null) 0 else GAUGE_DP) + (message.actions.size + 1) / 2 * ROW_DP
}
