// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** How often, in milliseconds, the pendulum is drawn anew. */
private const val PENDULUM_BEAT = 100L

/** The pendulum swings this many degrees to either side, once to and fro in this many seconds. */
private const val SWING_DEGREES = 4f
private const val SWING_SECONDS = 2.4f

/**
 * What hangs behind the board of the shield clock: the weights on their chains and the pendulum,
 * all long enough to leave the picture. The weights sink by the minute, [wound] going from 0 to 1
 * through the twelve hours: they are drawn once into a picture that reaches below the clock's own
 * room, and only the pendulum is drawn anew as it swings.
 */
@Composable
internal fun ShieldWorks(color: Color, wound: Float, modifier: Modifier, still: Boolean) {
    val seconds = runningSeconds(still, PENDULUM_BEAT)
    // One picture for the weights, drawn over again as they sink, not a new one every minute.
    val sheet = remember { arrayOfNulls<ImageBitmap>(1) }
    DisposableEffect(Unit) { onDispose { sheet[0]?.asAndroidBitmap()?.recycle() } }
    Spacer(
        modifier.drawWithCache {
            val side = shieldSide(size)
            val left = (size.width - side) / 2
            // The lower edge of the board.
            val bottom = side * 1.42f
            val middle = left + side / 2
            val line = shade(color, SHIELD_LINE)
            val room = Size(size.width, size.height * 1.3f)
            val weights = fitting(sheet, max(1, room.width.toInt()), max(1, room.height.toInt()))
            CanvasDrawScope().draw(this, layoutDirection, Canvas(weights), room) {
                drawRect(Color.Transparent, blendMode = BlendMode.Clear)
                val wood = shade(color, SHIELD_WOOD)
                val paint = shade(color, SHIELD_PAINT)
                weight(line, paint, wood, left + side * 0.27f, bottom, side * (0.1f + 1.3f * wound), side * 0.085f)
                weight(line, paint, wood, left + side * 0.73f, bottom, side * (1.4f - 1.3f * wound), side * 0.085f)
            }
            onDrawBehind {
                drawImage(weights)
                pendulum(shade(color, SHIELD_DEEP), line, seconds.floatValue, middle, bottom, side)
            }
        },
    )
}

/** The picture kept in [sheet] if it is [wide] by [high]; otherwise a new one of that size, kept in its place. */
private fun fitting(sheet: Array<ImageBitmap?>, wide: Int, high: Int): ImageBitmap =
    sheet[0]?.takeIf { it.width == wide && it.height == high }
        ?: ImageBitmap(wide, high).also {
            sheet[0]?.asAndroidBitmap()?.recycle()
            sheet[0] = it
        }

/** The pendulum as it hangs after [seconds]: a rod from behind the board down to a bob with two rings. */
private fun DrawScope.pendulum(deep: Color, line: Color, seconds: Float, middle: Float, bottom: Float, side: Float) {
    val swing = SWING_DEGREES * sin(seconds * 2f * PI.toFloat() / SWING_SECONDS)
    rotate(swing, Offset(middle, bottom - side * 0.1f)) {
        val bob = Offset(middle, bottom + side * 1.15f)
        drawLine(line, Offset(middle, bottom - side * 0.1f), bob, side * 0.012f)
        drawCircle(deep, side * 0.085f, bob)
        drawCircle(line, side * 0.085f, bob, style = Stroke(side * 0.01f))
        drawCircle(line, side * 0.035f, bob, style = Stroke(side * 0.006f))
    }
}

/**
 * A weight as the shield clocks had them: a slim cylinder hanging [drop] below [y] on its chain.
 * Drawn flat and in the same lines as the board, with a turned band near each end.
 */
private fun DrawScope.weight(line: Color, paint: Color, wood: Color, x: Float, y: Float, drop: Float, wide: Float) {
    val stroke = wide * 0.09f
    // The chain, link by link, and the eye it hooks into.
    val link = wide * 0.26f
    var at = y
    while (at < y + drop - link * 1.6f) {
        drawOval(paint, Offset(x - link * 0.2f, at), Size(link * 0.4f, link), style = Stroke(stroke * 0.45f))
        at += link * 0.8f
    }
    val head = y + drop
    drawCircle(line, wide * 0.14f, Offset(x, head - wide * 0.14f), style = Stroke(stroke * 0.7f))
    val long = wide * 4.4f
    val round = CornerRadius(wide * 0.18f)
    drawRoundRect(wood, Offset(x - wide / 2, head), Size(wide, long), round)
    drawRoundRect(line, Offset(x - wide / 2, head), Size(wide, long), round, style = Stroke(stroke))
    for (band in floatArrayOf(0.07f, 0.1f, 0.9f, 0.93f)) {
        drawLine(paint, Offset(x - wide / 2, head + long * band), Offset(x + wide / 2, head + long * band), stroke * 0.5f)
    }
}
