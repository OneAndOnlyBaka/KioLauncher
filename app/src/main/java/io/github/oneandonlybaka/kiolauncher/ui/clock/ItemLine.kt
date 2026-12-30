// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.Reading
import kotlinx.coroutines.delay

/** Two seconds for one turn of a spinner. */
private const val STEP_MS = 2_000L / SPINNER_STEPS

/** Counts the steps of a spinner, and stands while nobody can see it. */
@Composable
private fun spinnerStep(still: Boolean): State<Int> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(0, still, lifecycle) {
        if (!still) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(STEP_MS)
                value = (value + 1) % SPINNER_STEPS
            }
        }
    }
}

/**
 * One line from Home Assistant in the manner of a clock: icon, words, and how far it is. The words give way where the
 * room is short, the figures never. [high] is the size of the writing.
 */
@Composable
internal fun ItemLine(
    line: BoardLine,
    skin: ItemSkin,
    color: Color,
    high: Dp,
    still: Boolean,
    modifier: Modifier = Modifier,
    /** How far it is stands below the words, where the room beside a clock is narrow. */
    stacked: Boolean = false,
    /** The room is narrow, but there is none below either: the bar is short, for the sake of the words. */
    shortBar: Boolean = false,
    /** Writes the words where the clock has a lettering of its own. */
    words: @Composable (Modifier) -> Unit = { Words(line.text, skin.writing(color), high, if (stacked) 2 else 1, it) },
) {
    if (!stacked) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.5f)) {
            Named(line, skin, color, high, words)
            Measured(line, skin, color, high, still, Modifier.width(high * if (shortBar) BAR_LENGTH / 2 else BAR_LENGTH))
            Remark(line, skin, color, high)
        }
        return
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(high * 0.3f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.4f)) {
            Named(line, skin, color, high, words)
            if (line.reading == null) Remark(line, skin, color, high)
        }
        if (line.reading != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.4f)) {
                // The bar gives way to the figures.
                Measured(line, skin, color, high, still, Modifier.weight(1f, fill = false).width(high * BAR_LENGTH))
                Remark(line, skin, color, high)
            }
        }
    }
}

@Composable
private fun RowScope.Named(line: BoardLine, skin: ItemSkin, color: Color, high: Dp, words: @Composable (Modifier) -> Unit) {
    if (line.icon != null) ItemPicture(line.icon, skin, color, high * ICON_SIZE)
    words(Modifier.weight(1f, fill = false))
}

/** The icon [name] in the manner of a clock. Its place is kept while the picture is being looked up, so that nothing jumps. */
@Composable
internal fun ItemPicture(name: String, skin: ItemSkin, color: Color, side: Dp) {
    val outline = iconOutline(name)
    Canvas(Modifier.size(side)) { if (outline != null) with(skin) { picture(outline, color) } }
}

@Composable
internal fun ItemSpinner(skin: ItemSkin, color: Color, side: Dp, still: Boolean) {
    val step = spinnerStep(still)
    // Read while drawing: only this picture is made anew at each step, not the whole line.
    Canvas(Modifier.size(side)) { with(skin) { spinner(step.value, color) } }
}

@Composable
internal fun ItemBar(part: Float, skin: ItemSkin, color: Color, high: Dp, modifier: Modifier) {
    Canvas(modifier.height(high * 0.5f)) {
        // Where a crowded clock leaves no room the canvas has no height, and a pattern would never reach its end.
        if (size.height < 1f) return@Canvas
        val turned = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        scale(turned, 1f) { with(skin) { bar(part, color) } }
    }
}

@Composable
private fun Measured(line: BoardLine, skin: ItemSkin, color: Color, high: Dp, still: Boolean, bar: Modifier) {
    when (val reading = line.reading) {
        null -> Unit
        Reading.Spinner -> ItemSpinner(skin, color, high, still)
        is Reading.Bar -> {
            ItemBar(reading.part, skin, color, high, bar)
            skin.Figures(reading.figures, reading.countdown, color, high * 0.9f)
        }
    }
}

/** Whose turn it is in the category, and how many urgent ones wait. */
@Composable
internal fun Remark(line: BoardLine, skin: ItemSkin, color: Color, high: Dp) {
    val text = listOfNotNull(line.turn, line.waiting.takeIf { it > 0 }?.let { "+$it" }).joinToString("  ").ifEmpty { return }
    Text(
        text,
        style = skin.writing(color.copy(alpha = color.alpha * 0.7f)).copy(fontSize = with(LocalDensity.current) { (high * 0.6f).toSp() }),
        maxLines = 1,
        softWrap = false,
    )
}

private const val BAR_LENGTH = 5f

/** The side of an icon, in heights of the writing beside it. */
internal const val ICON_SIZE = 1.35f
