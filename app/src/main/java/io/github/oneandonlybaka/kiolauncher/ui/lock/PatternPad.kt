// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.hypot

/** Dots along one side of the pad, and all of them. */
private const val SIDE = 3
private const val DOT_COUNT = SIDE * SIDE

/** How near the middle of a dot a finger has to come to take it, in parts of a cell. */
private const val HIT_RADIUS = 0.32f

/** The middle of dot [index] on a pad whose cells are [cell] wide. */
private fun dotCentre(index: Int, cell: Float) = Offset(cell * (index % SIDE + 0.5f), cell * (index / SIDE + 0.5f))

/** The dot (0..8, row by row) that [position] touches on a pad whose cells are [cell] wide, or null between dots. */
internal fun patternDotAt(position: Offset, cell: Float): Int? =
    (0 until DOT_COUNT).firstOrNull { index ->
        val centre = dotCentre(index, cell)
        hypot(position.x - centre.x, position.y - centre.y) < cell * HIT_RADIUS
    }

/**
 * 3×3 pattern pad. The finger connects dots; lifting it reports the dots in order (0..8, row by row).
 * The drawn line can be hidden so onlookers do not see the pattern.
 */
@Composable
fun PatternPad(
    color: Color,
    enabled: Boolean,
    description: String,
    onPattern: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dots = remember { mutableStateListOf<Int>() }
    var finger by remember { mutableStateOf<Offset?>(null) }

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                followFinger(dots, onFinger = { finger = it }, onPattern = onPattern)
            },
    ) {
        drawPattern(dots, finger, color, enabled)
    }
}

/** Collects the dots a finger passes over into [dots] and reports them when it is lifted. */
private suspend fun PointerInputScope.followFinger(dots: MutableList<Int>, onFinger: (Offset?) -> Unit, onPattern: (List<Int>) -> Unit) {
    fun hit(position: Offset): Int? = patternDotAt(position, size.width / SIDE.toFloat())
    // Handled by hand instead of detectDragGestures: the first dot has to count
    // from the moment the finger lands, not only after it moved past the touch slop.
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        dots.clear()
        hit(down.position)?.let(dots::add)
        onFinger(down.position)
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            change.consume()
            onFinger(change.position)
            hit(change.position)?.let { if (it !in dots) dots.add(it) }
        }
        val result = dots.toList()
        dots.clear()
        onFinger(null)
        if (result.isNotEmpty()) onPattern(result)
    }
}

/** The nine dots, the line through those that are taken, and from the last of them to the finger. */
private fun DrawScope.drawPattern(dots: List<Int>, finger: Offset?, color: Color, enabled: Boolean) {
    val cell = size.width / SIDE.toFloat()
    val line = color.copy(alpha = 0.55f)
    for (i in 1 until dots.size) {
        drawLine(line, dotCentre(dots[i - 1], cell), dotCentre(dots[i], cell), strokeWidth = cell * 0.06f, cap = StrokeCap.Round)
    }
    val last = dots.lastOrNull()
    if (last != null && finger != null) {
        drawLine(line, dotCentre(last, cell), finger, strokeWidth = cell * 0.06f, cap = StrokeCap.Round)
    }
    for (i in 0 until DOT_COUNT) {
        val selected = i in dots
        drawCircle(color.copy(alpha = if (enabled) 0.25f else 0.1f), cell * 0.2f, dotCentre(i, cell))
        drawCircle(color.copy(alpha = if (enabled) 1f else 0.3f), cell * (if (selected) 0.11f else 0.06f), dotCentre(i, cell))
    }
}
