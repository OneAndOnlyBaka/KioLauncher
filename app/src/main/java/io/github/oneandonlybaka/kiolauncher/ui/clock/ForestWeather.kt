// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.sin

/** What the weather report of Home Assistant means for the wood. */
internal data class Sky(
    val rain: Int = 0,
    val snow: Boolean = false,
    val hail: Boolean = false,
    val fog: Boolean = false,
    val lightning: Boolean = false,
    val stars: Boolean = false,
    val shafts: Boolean = false,
    /** How much stronger than usual the wind blows. */
    val gale: Float = 1f,
) {
    val falling get() = rain > 0 || snow || hail

    companion object {
        fun of(condition: String?): Sky = when (condition) {
            "sunny" -> Sky(shafts = true, gale = 0.7f)
            "clear-night" -> Sky(stars = true, gale = 0.7f)
            "partlycloudy" -> Sky(shafts = true)
            "fog" -> Sky(fog = true, gale = 0.4f)
            "rainy" -> Sky(rain = 70)
            "pouring" -> Sky(rain = 190, gale = 1.5f)
            "snowy" -> Sky(snow = true, gale = 0.6f)
            "snowy-rainy" -> Sky(rain = 50, snow = true)
            "hail" -> Sky(hail = true, gale = 1.3f)
            "lightning" -> Sky(lightning = true, gale = 1.6f)
            "lightning-rainy" -> Sky(rain = 150, lightning = true, gale = 1.8f)
            "windy", "windy-variant" -> Sky(gale = 2.6f)
            else -> Sky()
        }
    }
}

/**
 * The weather in front of the wood, at running second [t]: fog, the wind, and what falls from the
 * [sky]. Stars and sunlight are not drawn here: they lie behind the trees.
 */
internal fun DrawScope.weather(color: Color, sky: Sky, t: Float) {
    if (sky.fog) fog(color, t)
    streaks(color.copy(alpha = 0.10f), t, if (sky.gale > 1.5f) 7 else 3, sky.gale)
    if (sky.rain > 0) rain(color, t, sky.rain, sky.gale)
    if (sky.hail) hail(color, t)
    if (sky.snow) snow(color, t, sky.gale)
    if (sky.lightning) lightning(color, t)
}

/** Stars and a thin moon in the gaps between the tree tops. */
internal fun DrawScope.stars(color: Color, t: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until 60) {
        val twinkle = 0.5f + 0.5f * sin(t * (0.6f + chance(81, i)) + i)
        drawCircle(color.copy(alpha = 0.18f + 0.3f * twinkle), h * 0.0028f, Offset(chance(83, i) * w, chance(85, i) * h * 0.5f))
    }
    val centre = Offset(0.8f * w, 0.14f * h)
    val moon = Path().apply { addOval(Rect(centre, h * 0.045f)) }
    val bite = Path().apply { addOval(Rect(centre + Offset(h * 0.022f, -h * 0.008f), h * 0.04f)) }
    drawPath(Path().apply { op(moon, bite, PathOperation.Difference) }, color.copy(alpha = 0.5f))
}

/** Sunlight falling in slanted shafts between the trunks. */
internal fun DrawScope.shafts(color: Color, t: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until 5) {
        val x = (0.12f + 0.19f * i + 0.06f * chance(91, i)) * w
        val wide = h * (0.035f + 0.05f * chance(93, i))
        val glow = 0.035f + 0.02f * sin(t * 0.21f + i * 1.7f)
        val shaft = Path().apply {
            moveTo(x, 0f)
            lineTo(x + wide, 0f)
            lineTo(x + wide * 2.2f - h * 0.33f, h * 0.95f)
            lineTo(x - wide * 0.6f - h * 0.33f, h * 0.95f)
            close()
        }
        drawPath(shaft, Brush.verticalGradient(0f to color.copy(alpha = glow), 1f to Color.Transparent))
    }
}

/** Banks of fog drifting through at different heights. */
private fun DrawScope.fog(color: Color, t: Float) {
    val w = size.width
    val h = size.height
    drawRect(Color.Black.copy(alpha = 0.25f))
    for (i in 0 until 6) {
        val wide = w * (0.5f + 0.4f * chance(101, i))
        val x = ((t * (0.006f + 0.006f * chance(103, i)) + chance(105, i)) % 1.6f - 0.4f) * w
        val y = (0.35f + 0.11f * i) * h
        val high = h * (0.07f + 0.05f * chance(107, i))
        drawOval(
            Brush.radialGradient(listOf(color.copy(alpha = 0.10f), Color.Transparent), Offset(x, y), wide / 2),
            Offset(x - wide / 2, y - high / 2),
            Size(wide, high),
        )
    }
}

private fun DrawScope.rain(color: Color, t: Float, drops: Int, gale: Float) {
    val w = size.width
    val h = size.height
    val slant = 0.08f * gale
    val paint = color.copy(alpha = 0.22f)
    for (i in 0 until drops) {
        val fall = (t * (1.5f + 0.7f * chance(111, i)) + chance(113, i)) % 1f
        val x = ((chance(115, i) * 1.2f + slant * fall) % 1.2f - 0.1f) * w
        val y = fall * h
        val long = h * (0.03f + 0.025f * chance(117, i))
        drawLine(paint, Offset(x, y), Offset(x + long * slant * 1.6f, y + long), h * 0.0022f)
    }
}

private fun DrawScope.hail(color: Color, t: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until 60) {
        val fall = (t * (1.8f + 0.8f * chance(121, i)) + chance(123, i)) % 1f
        drawCircle(color.copy(alpha = 0.4f), h * 0.0045f, Offset((chance(125, i) + 0.03f * fall) % 1f * w, fall * h))
    }
}

private fun DrawScope.snow(color: Color, t: Float, gale: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until 110) {
        val fall = (t * (0.05f + 0.06f * chance(131, i)) + chance(133, i)) % 1f
        val drift = 0.02f * sin(t * 0.7f + i) + 0.05f * gale * fall
        val x = ((chance(135, i) + drift) % 1f + 1f) % 1f
        drawCircle(color.copy(alpha = 0.25f + 0.3f * chance(137, i)), h * (0.003f + 0.004f * chance(139, i)), Offset(x * w, fall * h))
    }
}

/** Now and then a flash lights the whole wood for a moment, with the bolt in the sky. */
private fun DrawScope.lightning(color: Color, t: Float) {
    val every = 9f
    val strike = (t / every).toInt()
    val into = t - strike * every - 3f * chance(141, strike)
    if (into < 0f || into > 0.45f || (into > 0.16f && into < 0.26f)) return
    val w = size.width
    val h = size.height
    drawRect(color.copy(alpha = 0.10f))
    var x = (0.15f + 0.7f * chance(143, strike)) * w
    var y = 0f
    val bolt = Path().apply {
        moveTo(x, y)
        for (i in 0 until 7) {
            x += (chance(145 + strike, i) - 0.5f) * h * 0.12f
            y += h * 0.065f
            lineTo(x, y)
        }
    }
    drawPath(bolt, color.copy(alpha = 0.7f), style = Stroke(width = h * 0.005f))
}

/** Thin lines of wind drifting across the sky above the trees. */
private fun DrawScope.streaks(color: Color, t: Float, count: Int, gale: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val speed = (0.035f + 0.015f * i) * gale
        val x = ((t * speed + chance(5, i)) % 1.4f) - 0.2f
        val y = (0.30f + 0.6f * chance(7, i)) * h
        val long = w * (0.10f + 0.04f * i)
        val path = Path().apply {
            moveTo(x * w, y)
            for (s in 1..12) {
                val f = s / 12f
                lineTo(x * w + long * f, y + sin(f * 2f * PI.toFloat() + t * 0.8f + i) * h * 0.006f)
            }
        }
        drawPath(path, color, style = Stroke(width = h * 0.003f, cap = StrokeCap.Round))
    }
}
