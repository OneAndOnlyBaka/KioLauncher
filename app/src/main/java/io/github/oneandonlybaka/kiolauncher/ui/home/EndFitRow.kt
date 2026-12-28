// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A row that keeps to its end: of what is put into it, as many whole things as fit are shown,
 * counted from the last. What does not fit is left out, not cut through: a longer time of day or
 * longer words in another language cost the first things in the row, never half a word. Only the
 * last thing is never left out.
 */
@Composable
fun EndFitRow(modifier: Modifier = Modifier, spacing: Dp = 12.dp, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        // The last one always stays, squeezed if it must be; the others are shown whole or not at all.
        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(if (index == measurables.lastIndex) Constraints(maxWidth = constraints.maxWidth) else Constraints())
        }
        val kept = ArrayList<Placeable>()
        var used = 0
        for (placeable in placeables.asReversed()) {
            val need = placeable.width + if (kept.isEmpty()) 0 else gap
            if (kept.isNotEmpty() && used + need > constraints.maxWidth) break
            used += need
            kept.add(0, placeable)
        }
        val height = (kept.maxOfOrNull { it.height } ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(used.coerceAtLeast(constraints.minWidth), height) {
            var x = 0
            for (placeable in kept) {
                placeable.placeRelative(x, (height - placeable.height) / 2)
                x += placeable.width + gap
            }
        }
    }
}
