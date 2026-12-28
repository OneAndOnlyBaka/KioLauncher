// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import java.time.LocalDateTime
import kotlin.math.min

/** A plain dial: a stroke for every minute, three hands. */
@Composable
internal fun AnalogClock(now: LocalDateTime, color: Color, modifier: Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val r = min(size.width, size.height) / 2f
        val c = center
        for (i in 0 until 60) {
            val major = i % 5 == 0
            drawLine(
                color.copy(alpha = if (major) 0.9f else 0.3f),
                onDial(c, i * 6.0, r * (if (major) 0.86f else 0.93f)),
                onDial(c, i * 6.0, r * 0.98f),
                strokeWidth = r * (if (major) 0.025f else 0.01f),
                cap = StrokeCap.Round,
            )
        }
        val minute = now.minute + now.second / 60.0
        val hour = (now.hour % 12) + minute / 60.0
        drawLine(color, c, onDial(c, hour * 30.0, r * 0.5f), strokeWidth = r * 0.05f, cap = StrokeCap.Round)
        drawLine(color, c, onDial(c, minute * 6.0, r * 0.78f), strokeWidth = r * 0.032f, cap = StrokeCap.Round)
        drawLine(color.copy(alpha = 0.6f), c, onDial(c, now.second * 6.0, r * 0.84f), strokeWidth = r * 0.012f, cap = StrokeCap.Round)
        drawCircle(color, r * 0.04f, c)
    }
}
