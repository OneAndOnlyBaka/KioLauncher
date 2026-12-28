// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * A small picture for one of Home Assistant's weather conditions, in the colour of the clock.
 * Drawn here from circles and lines; no icon set from third parties.
 */
@Composable
fun WeatherIcon(condition: String, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    // Drawn solid and dimmed as a whole, so shapes that overlap do not show through each other.
    val color = tint.copy(alpha = 1f)
    Canvas(
        modifier
            .size(size)
            .graphicsLayer { alpha = tint.alpha; compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        condition(condition, color)
    }
}

/** Home Assistant's names for the weather, each as its picture. */
private fun DrawScope.condition(name: String, color: Color) {
    when (name) {
        "sunny" -> sun(color, 0.5f, 0.5f, 0.2f)
        "clear-night" -> moon(color)
        "partlycloudy" -> {
            sun(color, 0.34f, 0.34f, 0.14f)
            cloud(color, 0.56f)
        }
        "cloudy" -> cloud(color, 0.5f)
        "fog" -> {
            cloud(color, 0.36f)
            for (i in 0..1) line(color, 0.2f, 0.74f + i * 0.14f, 0.8f, 0.74f + i * 0.14f)
        }
        "rainy" -> {
            cloud(color, 0.38f)
            for (i in 0..2) line(color, 0.36f + i * 0.17f, 0.7f, 0.3f + i * 0.17f, 0.88f)
        }
        "pouring" -> {
            cloud(color, 0.34f)
            for (i in 0..3) line(color, 0.3f + i * 0.15f, 0.64f, 0.2f + i * 0.15f, 0.94f)
        }
        "snowy" -> {
            cloud(color, 0.38f)
            for (i in 0..2) dot(color, 0.32f + i * 0.18f, 0.74f + (i % 2) * 0.14f, 0.045f)
        }
        "snowy-rainy" -> {
            cloud(color, 0.38f)
            line(color, 0.38f, 0.7f, 0.32f, 0.88f)
            dot(color, 0.52f, 0.8f, 0.045f)
            line(color, 0.72f, 0.7f, 0.66f, 0.88f)
        }
        "hail" -> {
            cloud(color, 0.38f)
            for (i in 0..2) dot(color, 0.32f + i * 0.18f, 0.8f, 0.06f)
        }
        "lightning" -> {
            cloud(color, 0.36f)
            bolt(color, 0.5f)
        }
        "lightning-rainy" -> {
            cloud(color, 0.36f)
            bolt(color, 0.42f)
            line(color, 0.7f, 0.7f, 0.64f, 0.88f)
            line(color, 0.26f, 0.7f, 0.2f, 0.88f)
        }
        "windy", "windy-variant" -> {
            line(color, 0.12f, 0.36f, 0.7f, 0.36f)
            line(color, 0.12f, 0.54f, 0.88f, 0.54f)
            line(color, 0.12f, 0.72f, 0.56f, 0.72f)
        }
        else -> {
            // Something out of the ordinary, or a condition newer than this launcher.
            line(color, 0.5f, 0.2f, 0.5f, 0.62f)
            dot(color, 0.5f, 0.8f, 0.05f)
        }
    }
}

private fun DrawScope.at(x: Float, y: Float) = Offset(x * size.width, y * size.height)

private fun DrawScope.line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float) =
    drawLine(color, at(x1, y1), at(x2, y2), strokeWidth = size.minDimension * 0.07f, cap = StrokeCap.Round)

private fun DrawScope.dot(color: Color, x: Float, y: Float, radius: Float) =
    drawCircle(color, size.minDimension * radius, at(x, y))

private fun DrawScope.sun(color: Color, x: Float, y: Float, radius: Float) {
    drawCircle(color, size.minDimension * radius, at(x, y))
    for (i in 0 until 8) {
        val angle = Math.PI * i / 4
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        line(color, x + dx * radius * 1.5f, y + dy * radius * 1.5f, x + dx * radius * 2.05f, y + dy * radius * 2.05f)
    }
}

private fun DrawScope.moon(color: Color) {
    val r = size.minDimension * 0.32f
    val full = Path().apply { addOval(Rect(at(0.5f, 0.5f), r)) }
    val bite = Path().apply { addOval(Rect(at(0.64f, 0.38f), r * 0.85f)) }
    drawPath(Path().apply { op(full, bite, PathOperation.Difference) }, color)
}

/** A cloud whose flat underside sits at about [y] + 0.16 of the height. */
private fun DrawScope.cloud(color: Color, y: Float) {
    val s = size.minDimension
    drawCircle(color, s * 0.15f, at(0.34f, y + 0.03f))
    drawCircle(color, s * 0.2f, at(0.52f, y - 0.06f))
    drawCircle(color, s * 0.14f, at(0.7f, y + 0.04f))
    drawRoundRect(
        color,
        topLeft = at(0.2f, y + 0.02f),
        size = Size(size.width * 0.64f, size.height * 0.16f),
        cornerRadius = CornerRadius(s * 0.08f),
    )
}

private fun DrawScope.bolt(color: Color, x: Float) {
    val path = Path().apply {
        moveTo(at(x + 0.06f, 0.6f).x, at(x, 0.6f).y)
        lineTo(at(x - 0.1f, 0.6f).x, at(x, 0.8f).y)
        lineTo(at(x, 0.8f).x, at(x, 0.8f).y)
        lineTo(at(x - 0.06f, 0.8f).x, at(x, 0.98f).y)
        lineTo(at(x + 0.12f, 0.8f).x, at(x, 0.74f).y)
        lineTo(at(x + 0.02f, 0.74f).x, at(x, 0.74f).y)
        close()
    }
    drawPath(path, color)
}
