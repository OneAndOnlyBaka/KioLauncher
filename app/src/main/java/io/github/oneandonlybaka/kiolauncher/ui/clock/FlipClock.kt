// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import java.time.LocalDateTime

internal val FLIP_CARD = Color(0xFF1B1F27)

/** The time on four split-flap cards, each [cardHeight] high. */
@Composable
internal fun FlipClock(now: LocalDateTime, color: Color, cardHeight: Dp) {
    // Hours stand left of the minutes in every language, also where writing runs from the right.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) { FlipCards(now, color, cardHeight) }
}

@Composable
private fun FlipCards(now: LocalDateTime, color: Color, cardHeight: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(cardHeight * 0.08f), verticalAlignment = Alignment.CenterVertically) {
        for ((index, ch) in hhmm(now).filter { it != ':' }.withIndex()) {
            if (index == 2) Box(Modifier.width(cardHeight * 0.1f))
            FlipCard(ch.toString().trim(), color, cardHeight)
        }
    }
}

/** One card with a sign on it and the fold across its middle. */
@Composable
internal fun FlipCard(sign: String, color: Color, cardHeight: Dp) {
    Box(
        Modifier
            .height(cardHeight)
            .width(cardHeight * 0.68f)
            .clip(RoundedCornerShape(cardHeight * 0.1f))
            .background(FLIP_CARD),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            sign,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = with(LocalDensity.current) { (cardHeight * 0.72f).toSp() },
        )
        // The fold line of the split-flap card.
        Box(
            Modifier
                .fillMaxWidth()
                .height(cardHeight * 0.02f)
                .background(Color.Black.copy(alpha = 0.7f)),
        )
    }
}
