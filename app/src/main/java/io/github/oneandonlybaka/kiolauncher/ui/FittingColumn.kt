// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/** How much smaller than usual something is drawn so that all of it is seen. */
internal object Fit {
    /** Smaller than this no button could be hit safely any more. */
    const val SMALLEST = 0.6f

    /** Aims a little lower: rounding must not leave a pixel over. */
    private const val MARGIN = 0.99f

    /** It becomes larger again only if it gains this much, or a line that breaks at one size only would make it flicker. */
    private const val WORTH = 1.1f

    /** The next scale, where [content] is the height at the present [scale] and [room] the height there is. */
    fun next(scale: Float, content: Int, room: Int): Float {
        if (content <= 0 || room <= 0) return scale
        val wanted = if (content <= room && scale == 1f) 1f else (room * MARGIN * scale / content).coerceIn(SMALLEST, 1f)
        return if (content > room || wanted > scale * WORTH) wanted else scale
    }
}

/**
 * A column whose content becomes smaller as a whole, writing, buttons and spaces alike, until it fits the height there is. It
 * can be scrolled only where that would make it too small.
 */
@Composable
internal fun FittingColumn(
    modifier: Modifier = Modifier,
    spacing: Dp,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    // Not drawn before its size is found, or it would be seen to shrink.
    var found by remember { mutableStateOf(false) }
    val room = remember { intArrayOf(0) }
    // The scale the content below is made for. While it is measured, [scale] may already be the next one.
    val drawn = scale
    val density = LocalDensity.current
    Box(
        modifier
            .layout { measurable, limits ->
                room[0] = if (limits.maxHeight == Constraints.Infinity) 0 else limits.maxHeight
                val placeable = measurable.measure(limits)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .graphicsLayer { alpha = if (found) 1f else 0f }
            .verticalScroll(rememberScrollState())
            .layout { measurable, limits ->
                val placeable = measurable.measure(limits)
                val next = Fit.next(drawn, placeable.height, room[0])
                scale = next
                if (next == drawn) found = true
                // The content is made anew for the next picture only. In this one it is drawn smaller as it is, or its end would be cut off.
                val shrink = (next / drawn).coerceAtMost(1f)
                layout(placeable.width, (placeable.height * shrink).roundToInt()) {
                    placeable.placeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleX = shrink
                        scaleY = shrink
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalDensity provides Density(density.density * drawn, density.fontScale)) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing), horizontalAlignment = horizontalAlignment, content = content)
        }
    }
}
