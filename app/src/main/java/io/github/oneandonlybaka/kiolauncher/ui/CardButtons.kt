// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse
import io.github.oneandonlybaka.kiolauncher.ui.clock.icon
import io.github.oneandonlybaka.kiolauncher.ui.clock.iconOutline

private val TILE_HEIGHT = 88.dp

/** On a low display, such as one of five inches lying on its side: what matters has to be seen without scrolling. */
private val TILE_HEIGHT_LOW = 64.dp
private const val LOW_DISPLAY_DP = 600
private const val LOW_UPRIGHT_DP = 1100

private val TILE_GAP = 16.dp
private val TILE_GAP_LOW = 12.dp

/** Between two buttons of which one does the opposite of the other. */
@Composable
internal fun oppositeGap(): Dp = if (lowDisplay()) 24.dp else 32.dp

/** What keeps the button that ends a call away from the others, on top of the space between the parts of a card. */
internal val END_GAP = 8.dp

/** From this width on more than two buttons stand side by side. */
private val WIDE_ROW = 900.dp
private const val WIDE_COLUMNS = 4
private val WIDEST_TILE = 320.dp
private val ICON_SIZE = 28.dp
private val ICON_SIZE_LOW = 22.dp

/** Moving less than this leaves every button under the finger that reached for it. */
private val SHIFT_SLACK = 24.dp

private val AnswerGreen = Color(0xFF2E9E5B)
private val EndRed = Color(0xFFC6392F)

/** What a button of a card looks like: [Lit] for something that is switched on and must not be forgotten. */
enum class TileLook { Plain, Prominent, Answer, End, Lit }

/**
 * One button of a card. [id] says what it is for, which stays while its [label] changes (microphone off, microphone
 * on). [icon] is the name of one of the Material Design Icons. [wide]: has a row of its own.
 */
class CardAction(
    val id: String,
    val label: String,
    val icon: String? = null,
    val look: TileLook = TileLook.Plain,
    val wide: Boolean = false,
    val onClick: () -> Unit,
)

/** Puts [items] into rows of up to [columns]; one that [isWide] stands alone. */
internal fun <T> tileRows(items: List<T>, columns: Int, isWide: (T) -> Boolean): List<List<T>> {
    val rows = mutableListOf<MutableList<T>>()
    var open = false
    for (item in items) {
        val alone = isWide(item)
        if (alone || !open || rows.last().size == columns) rows += mutableListOf(item) else rows.last() += item
        open = !alone
    }
    return rows
}

/**
 * The buttons of a card: all of one height, and in a row of one width. [of] is what they are about, such as the
 * call: where that or the buttons change, touches do not count for a moment ([TapGuard]).
 */
@Composable
fun CardButtons(actions: List<CardAction>, of: Any?, modifier: Modifier = Modifier, gap: Dp = Dp.Unspecified) {
    val between = if (lowDisplay()) TILE_GAP_LOW else TILE_GAP
    if (actions.isEmpty()) return
    val guard = rememberTapGuard(of, actions.map { it.id })
    BoxWithConstraints(modifier.fillMaxWidth().guardedBy(guard), contentAlignment = Alignment.Center) {
        val columns = if (maxWidth >= WIDE_ROW) WIDE_COLUMNS else 2
        val rows = tileRows(actions, columns) { it.wide }
        val width = if (columns == WIDE_COLUMNS) WIDEST_TILE * rows.maxOf { it.size } else Dp.Unspecified
        Column(Modifier.widthIn(max = width), verticalArrangement = Arrangement.spacedBy(between)) {
            for (row in rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.takeOrElse { between })) {
                    for (action in row) Tile(action, Modifier.weight(1f)) { if (guard.allows()) action.onClick() }
                }
            }
        }
    }
}

/** A guard for buttons that are about [keys]; [guardedBy] tells it of touches. */
@Composable
internal fun rememberTapGuard(vararg keys: Any?): TapGuard {
    val guard = remember { TapGuard() }
    remember(*keys) { guard.changed(SystemClock.uptimeMillis()) }
    return guard
}

/** Lets [guard] know where the buttons are and when a finger comes down on them, without taking the touch away. */
internal fun Modifier.guardedBy(guard: TapGuard): Modifier = composed {
    val slack = with(LocalDensity.current) { SHIFT_SLACK.toPx() }
    onGloballyPositioned {
        val at = it.positionOnScreen()
        guard.placed(at.x, at.y, slack, SystemClock.uptimeMillis())
    }.pointerInput(guard) {
        awaitEachGesture { guard.touched(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).uptimeMillis) }
    }
}

/** Whether the display is so low that a card has to save height. An upright one has the pictures above the card. */
@Composable
internal fun lowDisplay(): Boolean = LocalConfiguration.current.run {
    screenHeightDp < if (screenHeightDp > screenWidthDp) LOW_UPRIGHT_DP else LOW_DISPLAY_DP
}

/** Between the cards and the edge of the display. */
@Composable
internal fun cardMargin(): Dp = if (lowDisplay()) 8.dp else 16.dp

/** Between the edge of a card and what stands on it. */
@Composable
internal fun cardPadding(): Dp = if (lowDisplay()) 16.dp else 24.dp

/** Between the parts of a card. */
@Composable
internal fun cardSpacing(): Dp = if (lowDisplay()) 10.dp else 16.dp

/** The writing above the buttons, large enough beside them to be read from where one stands to touch them. */
internal object CardText {
    /** Who calls. */
    val name: TextStyle @Composable get() = MaterialTheme.typography.run { if (lowDisplay()) displaySmall else displayMedium }

    /** Who speaks, where there are several, and the title of a message. */
    val title: TextStyle @Composable get() = MaterialTheme.typography.run { if (lowDisplay()) headlineSmall else headlineLarge }

    /** What a call is doing, and what must not be overlooked. */
    val state: TextStyle @Composable get() = MaterialTheme.typography.run { if (lowDisplay()) titleLarge else headlineSmall }

    /** Everything longer. */
    val note: TextStyle @Composable get() = MaterialTheme.typography.run { if (lowDisplay()) titleMedium else titleLarge }
}

@Composable
private fun Tile(action: CardAction, modifier: Modifier, onClick: () -> Unit) {
    val low = lowDisplay()
    Button(
        onClick = onClick,
        modifier = modifier.height(if (low) TILE_HEIGHT_LOW else TILE_HEIGHT),
        shape = RoundedCornerShape(24.dp),
        colors = colorsOf(action.look),
        contentPadding = PaddingValues(horizontal = if (low) 8.dp else 16.dp, vertical = 8.dp),
    ) {
        if (action.icon != null) TileIcon(action.icon, if (low) ICON_SIZE_LOW else ICON_SIZE, Modifier.padding(end = if (low) 6.dp else 10.dp))
        TileLabel(action.label, Modifier.weight(1f, fill = false))
    }
}

/** Its place is kept while it is looked up, so that the writing does not jump. */
@Composable
private fun TileIcon(name: String, side: Dp, modifier: Modifier) {
    val outline = iconOutline(name)
    val color = LocalContentColor.current
    Canvas(modifier.size(side)) { if (outline != null) icon(outline, color, Offset.Zero, size.minDimension) }
}

@Composable
private fun colorsOf(look: TileLook): ButtonColors = when (look) {
    TileLook.Plain -> ButtonDefaults.filledTonalButtonColors()
    TileLook.Prominent -> ButtonDefaults.buttonColors()
    TileLook.Answer -> ButtonDefaults.buttonColors(containerColor = AnswerGreen, contentColor = Color.White)
    TileLook.End -> ButtonDefaults.buttonColors(containerColor = EndRed, contentColor = Color.White)
    TileLook.Lit -> ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface)
}

/**
 * Up to two lines, and smaller only where that is not enough: no word is broken in the middle, which the automatic
 * size of [Text] would do before it shrinks.
 */
@Composable
private fun TileLabel(text: String, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val room = constraints
        val fitting = remember(text, style, room) {
            SIZES.map { style.sized(it) }.firstOrNull { tried ->
                val laid = measurer.measure(text, tried, constraints = Constraints(maxWidth = room.maxWidth))
                laid.lineCount <= 2 && laid.size.height <= room.maxHeight && laid.multiParagraph.minIntrinsicWidth <= room.maxWidth
            } ?: style.sized(SIZES.last())
        }
        Text(text, style = fitting, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val SIZES = listOf(22, 20, 18, 16, 14)

private fun TextStyle.sized(size: Int) = copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp)
