// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.notify

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.oneandonlybaka.kiolauncher.board.Gauge
import io.github.oneandonlybaka.kiolauncher.board.Reading
import io.github.oneandonlybaka.kiolauncher.ui.clock.ItemBar
import io.github.oneandonlybaka.kiolauncher.ui.clock.ItemSkin
import io.github.oneandonlybaka.kiolauncher.ui.clock.ItemSpinner
import io.github.oneandonlybaka.kiolauncher.ui.clock.SPINNER_STEPS
import kotlinx.coroutines.delay

/** How far something is, in the look of the cards: a bar with its figures, or a spinner. */
@Composable
internal fun MessageGauge(gauge: Gauge, since: Long) {
    val color = MaterialTheme.colorScheme.primary
    val now by timeOf(gauge, since)
    val reading = Reading.of(gauge, since, now)
    val range = if (reading is Reading.Bar) ProgressBarRangeInfo(reading.part, 0f..1f) else ProgressBarRangeInfo.Indeterminate
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) { progressBarRangeInfo = range },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (reading) {
            Reading.Spinner -> ItemSpinner(CardSkin, color, 40.dp, still = false)
            is Reading.Bar -> {
                ItemBar(reading.part, CardSkin, color, 28.dp, Modifier.weight(1f))
                CardSkin.Figures(reading.figures, reading.countdown, MaterialTheme.colorScheme.onSurface, 26.dp)
            }
        }
    }
}

/** The time of day, which moves on only while a countdown runs and somebody can see it. */
@Composable
private fun timeOf(gauge: Gauge, since: Long) = LocalLifecycleOwner.current.lifecycle.let { lifecycle ->
    produceState(System.currentTimeMillis(), gauge, since, lifecycle) {
        value = System.currentTimeMillis()
        if (gauge !is Gauge.Countdown) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                val left = since + gauge.duration - value
                if (left <= 0) break
                // To the moment the figures change, so that no second is skipped.
                delay((left - 1) % 1000 + 1)
            }
        }
    }
}

/** Plain and round, as the buttons below it. */
private object CardSkin : ItemSkin() {
    private const val FAINT = 0.22f

    override fun figures(color: Color) = TextStyle(color = color, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")

    override fun DrawScope.bar(part: Float, color: Color) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(color.copy(alpha = FAINT), cornerRadius = round)
        // Never shorter than it is high, or its ends would not be round.
        if (part > 0) drawRoundRect(color, size = Size(maxOf(size.width * part, size.height), size.height), cornerRadius = round)
    }

    override fun DrawScope.spinner(step: Int, color: Color) {
        val r = size.minDimension / 2
        for (dot in 0 until SPINNER_STEPS) {
            val behind = Math.floorMod(step - dot, SPINNER_STEPS)
            rotate(dot * 360f / SPINNER_STEPS) {
                drawCircle(color.copy(alpha = (1f - behind * 0.1f).coerceAtLeast(FAINT)), r * 0.13f, Offset(center.x, center.y - r * 0.84f))
            }
        }
    }
}
