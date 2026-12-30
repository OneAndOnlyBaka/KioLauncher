// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.ClockBoard
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import io.github.oneandonlybaka.kiolauncher.photos.FolderTrouble
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFrame
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import io.github.oneandonlybaka.kiolauncher.ui.clock.BigClock
import io.github.oneandonlybaka.kiolauncher.ui.clock.ForestType
import io.github.oneandonlybaka.kiolauncher.ui.clock.FrontPage
import io.github.oneandonlybaka.kiolauncher.ui.clock.NewsWeather
import io.github.oneandonlybaka.kiolauncher.ui.clock.PhotoTable
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimerBoard
import io.github.oneandonlybaka.kiolauncher.ui.clock.rememberNow
import io.github.oneandonlybaka.kiolauncher.ui.clock.timerLabel
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardView
import io.github.oneandonlybaka.kiolauncher.weather.Weather
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** How far a finger travels on the rest screen for one percent of brightness. */
private const val DRAG_DP_PER_PERCENT = 4

/** The value of the dragged brightness while no finger is dragging. */
private const val NOT_DRAGGING = -1

/** The clock stands at one of this many places, in rows of [BURN_IN_COLUMNS], a new one every minute. */
private const val BURN_IN_PLACES = 8
private const val BURN_IN_COLUMNS = 4

/** More timers than this are only counted in the newspaper. */
private const val TIMER_ADS = 4

/** Free room left and right of the clock. */
private val CLOCK_MARGIN = 32.dp

/** How dark the plate is on which something is written over a picture. */
private const val PLATE_ALPHA = 0.72f

/** What the clock of the rest screen shows besides the time. */
private class ClockExtras(
    val lines: List<BoardLine>,
    val weather: Pair<String, String>?,
    val temperature: String?,
    val alarm: LocalDateTime?,
    val timers: List<KioTimer>,
    val message: NotifyMessage?,
    val warnings: List<String>,
    val dark: Boolean,
)

/**
 * Covers the launcher while it rests or is locked: the big clock, or a dashboard that can be read
 * but not operated. A tap wakes it, or brings up the pattern pad if the launcher is locked.
 */
@Composable
fun RestScreen(
    config: Config,
    locked: Boolean,
    /** The dashboard page below stays in sight instead of the clock; it is only covered against touches. */
    pageHeld: Boolean = false,
    restDashboard: DashboardController,
    photoFrame: PhotoFrame,
    /** The newest message, for the style that has a newspaper to print it in. */
    message: NotifyMessage? = null,
    /** The lines below the clock at a moment, in milliseconds, for a clock of a style. */
    board: (style: ClockStyle, now: Long) -> List<BoardLine>,
    /** The display is dark, though the launcher still draws. */
    dark: Boolean = false,
    weather: Pair<String, String>? = null,
    temperature: String? = null,
    alarm: LocalDateTime? = null,
    timers: List<KioTimer>,
    /** No network, battery nearly empty: shown small in a corner, in the colour of the clock. */
    warnings: List<String> = emptyList(),
    brightness: Int,
    onBrightness: (Int) -> Unit,
    onTools: () -> Unit,
    onWake: () -> Unit,
    blockedSeconds: () -> Int,
    onPattern: suspend (List<Int>) -> Boolean,
    onForgotten: (suspend (String) -> Boolean)?,
    /** Room to leave free at the end of the clock's line, where message cards lie. */
    clearEnd: Dp = 0.dp,
) {
    var askPattern by remember { mutableStateOf(false) }
    // Brightness while a finger is being dragged up or down; NOT_DRAGGING otherwise.
    val dragBrightness = remember { mutableIntStateOf(NOT_DRAGGING) }
    val now by rememberNow()
    val color = Color(config.clockColor.rgb)

    Box(
        Modifier
            .fillMaxSize()
            .background(if (pageHeld) Color.Transparent else Color.Black),
    ) {
        val nowMillis = remember(now) { System.currentTimeMillis() }
        val upright = LocalConfiguration.current.run { screenWidthDp < screenHeightDp }
        val dashboardShown = pageHeld || config.restDisplay == RestDisplay.Dashboard && restDashboard.error == null && !restDashboard.refused
        val forest = config.clockStyle == ClockStyle.Forest && !dashboardShown
        val photos = config.clockStyle == ClockStyle.Photos && !dashboardShown
        val corner = if (locked) DpSize.Zero else toolsCorner(forest)
        if (pageHeld) {
            // Nothing to draw: the page itself shows through.
        } else if (dashboardShown) {
            // Like the dashboard page itself: down to the edge, only clear of the status bar.
            DashboardView(restDashboard, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars))
        } else {
            // While the pattern is being drawn nothing behind it moves: the pad must follow the finger.
            val still = locked && askPattern
            val shown = ClockExtras(board(config.clockStyle, nowMillis), weather, temperature, alarm, timers, message, warnings, dark)
            if (photos) RestPhotos(photoFrame, config.photoCaptions, now, nowMillis, still, shown)
            else RestClock(config = config, color = color, now = now, nowMillis = nowMillis, forest = forest, still = still, extras = shown, clearEnd = clearEnd, corner = corner, upright = upright)
        }

        TouchLayer(
            brightness = brightness,
            dragBrightness = dragBrightness,
            onBrightness = onBrightness,
            onTap = { if (locked) askPattern = true else onWake() },
        )

        RestOverlays(
            // The newspaper has them among its news.
            warnings = if (photos) emptyList() else warnings,
            dragBrightness = dragBrightness.intValue,
            timersOverDashboard = if (dashboardShown) timers else emptyList(),
            nowMillis = nowMillis,
            // The table has no colour to choose, and white can be read on every photo's dark plate.
            color = if (photos) Color.White else color,
            forest = forest,
            onPhotos = photos,
            timersClear = Modifier.clearOf(corner, upright),
            onTools = onTools.takeIf { !locked },
        )

        if (locked && askPattern) {
            PatternPrompt(color = Color.White, blockedSeconds = blockedSeconds, onPattern = onPattern, onCancel = { askPattern = false }, onForgotten = onForgotten)
        }
    }
}

/** How far the clock is moved in this minute, so that it does not burn into the panel. */
internal fun burnInShift(minute: Int): DpOffset {
    val place = minute % BURN_IN_PLACES
    return DpOffset(((place % BURN_IN_COLUMNS) * 6 - 9).dp, ((place / BURN_IN_COLUMNS) * 8 - 4).dp)
}

/** The table with the photos. They change only while it is in sight. */
@Composable
private fun RestPhotos(frame: PhotoFrame, captions: Boolean, now: LocalDateTime, nowMillis: Long, still: Boolean, extras: ClockExtras) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(frame, still) {
        if (!still) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { frame.run() }
    }
    val table by frame.table.collectAsStateWithLifecycle()
    val troubles = extras.warnings + listOfNotNull(
        when (table.trouble) {
            FolderTrouble.NoneChosen -> stringResource(R.string.news_photo_no_folder)
            FolderTrouble.Unreachable -> stringResource(R.string.news_photo_unreachable)
            FolderTrouble.Empty -> stringResource(R.string.news_photo_empty)
            null -> null
        },
        table.unreadable?.let { stringResource(R.string.news_photo_unreadable, it) },
    )
    // What is urgent comes before the timers: the last ones go when the page is full.
    val (urgent, others) = extras.lines.partition { it.tone.urgent }
    val timers = extras.timers.sortedBy { it.left(nowMillis) }
    val ads = urgent + timers.take(TIMER_ADS).map { BoardLine(timerAd(it, nowMillis), icon = ClockBoard.TIMER_ICON) } +
        listOfNotNull((timers.size - TIMER_ADS).takeIf { it > 0 }?.let { BoardLine("+$it", icon = ClockBoard.TIMER_ICON) }) + others
    // The same page while nothing on it changes, so that it is not set anew every second.
    val page = remember(extras.message, troubles, ads) { FrontPage.of(extras.message?.title, extras.message?.message, troubles, ads) }
    val words = extras.weather?.let { Weather.conditionText(it.first) }?.let { stringResource(it) }
    PhotoTable(
        now = now,
        prints = table.prints,
        captions = captions,
        weather = extras.weather?.let { NewsWeather(it.first, words, extras.temperature) },
        page = page,
        shift = burnInShift(now.minute),
        still = still || extras.dark,
        modifier = Modifier.fillMaxSize(),
    )
}

/** The time above the name, so that a long name cannot push it out of the frame. */
@Composable
private fun timerAd(timer: KioTimer, now: Long): String =
    if (timer.paused) timerLabel(timer, now) else TimerJson.clock(timer.left(now)) + "\n" + timer.name.ifBlank { stringResource(R.string.timer) }

/** The clock in the style that is set: the woods over the whole screen, or a clock with the timers below it. */
@Composable
private fun RestClock(
    config: Config,
    color: Color,
    now: LocalDateTime,
    nowMillis: Long,
    forest: Boolean,
    still: Boolean,
    extras: ClockExtras,
    clearEnd: Dp,
    corner: DpSize,
    upright: Boolean,
) {
    val shift = burnInShift(now.minute)
    if (forest) {
        // The woods fill the whole screen; the clock writes timers and lines beside itself.
        BigClock(
            style = config.clockStyle,
            color = color,
            now = now,
            extras = extras.lines,
            weather = extras.weather,
            temperature = extras.temperature,
            alarm = extras.alarm,
            still = still,
            dark = extras.dark,
            forest = Color(config.forestColor.rgb),
            timers = extras.timers,
            nowMillis = nowMillis,
            clearEnd = clearEnd,
            shift = shift,
            corner = corner,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        ClockAboveTimers(config = config, color = color, now = now, nowMillis = nowMillis, still = still, extras = extras, clearEnd = clearEnd, shift = shift, corner = corner, upright = upright)
    }
}

@Composable
private fun ClockAboveTimers(
    config: Config,
    color: Color,
    now: LocalDateTime,
    nowMillis: Long,
    still: Boolean,
    extras: ClockExtras,
    clearEnd: Dp,
    shift: DpOffset,
    corner: DpSize,
    upright: Boolean,
) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BigClock(
            style = config.clockStyle,
            color = color,
            now = now,
            extras = extras.lines,
            weather = extras.weather,
            temperature = extras.temperature,
            alarm = extras.alarm,
            still = still,
            dark = extras.dark,
            // The clock has a margin itself, moves by up to 9 dp, and beside a card it is far from the corner.
            corner = DpSize((corner.width - CLOCK_MARGIN + 9.dp - clearEnd).coerceAtLeast(0.dp), corner.height),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // Pendulum and weights of the shield clock hang out of their picture. Above the
                // timers they end at the edge of the clock's room instead of crossing the lines.
                .then(if (extras.timers.isNotEmpty()) Modifier.clipToBounds() else Modifier)
                .padding(end = clearEnd)
                .padding(horizontal = CLOCK_MARGIN, vertical = 20.dp)
                // Upright the lines take the whole width and end above the corner. Timers do that for them.
                .padding(bottom = if (upright && extras.timers.isEmpty()) corner.height else 0.dp)
                .offset(x = shift.x, y = shift.y),
        )
        // The timers take their own room, so the clock never runs into them.
        // With the dark night clock the timers keep back as well.
        TimerBoard(
            timers = extras.timers,
            now = nowMillis,
            color = if (config.clockStyle == ClockStyle.Minimal) color.copy(alpha = 0.5f) else color,
            modifier = Modifier.clearOf(corner, upright).padding(bottom = 20.dp),
        )
    }
}

/** The way to alarms and timers with its margin, as large as its words are in the language of the tablet. */
@Composable
private fun toolsCorner(forest: Boolean): DpSize {
    val hand = if (forest) ForestType.written(Color.White) else TextStyle.Default
    val words = rememberTextMeasurer().measure(stringResource(R.string.clock_tools), MaterialTheme.typography.titleMedium.merge(hand), maxLines = 1)
    // The margin around the button and the one inside it, and a little air.
    return with(LocalDensity.current) { DpSize(words.size.width.toDp() + 16.dp + 12.dp + 12.dp, maxOf(words.size.height.toDp(), 48.dp) + 16.dp) }
}

/** Keeps what stands at the bottom in the middle clear of the [corner]: narrower where the panel lies, higher where it stands. */
private fun Modifier.clearOf(corner: DpSize, upright: Boolean): Modifier =
    if (upright) padding(bottom = corner.height) else padding(horizontal = corner.width)

/**
 * Takes every touch, so nothing below can be operated ("read only"). A tap is passed on; a drag
 * up or down anywhere makes the panel brighter or darker and shows in [dragBrightness] meanwhile.
 */
@Composable
private fun TouchLayer(brightness: Int, dragBrightness: MutableIntState, onBrightness: (Int) -> Unit, onTap: () -> Unit) {
    val currentBrightness by rememberUpdatedState(brightness)
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var start = 0
                var moved = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        start = currentBrightness
                        moved = 0f
                    },
                    onDragEnd = { dragBrightness.intValue = NOT_DRAGGING },
                    onDragCancel = { dragBrightness.intValue = NOT_DRAGGING },
                ) { _, amount ->
                    moved -= amount
                    val wanted = (start + moved / DRAG_DP_PER_PERCENT.dp.toPx()).roundToInt().coerceIn(0, 100)
                    if (wanted != dragBrightness.intValue) {
                        dragBrightness.intValue = wanted
                        onBrightness(wanted)
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
    )
}

/**
 * What lies over the clock or the dashboard: warnings, the brightness being dragged, the timers
 * where the dashboard has no place for them, and the way to alarms and timers ([onTools], null
 * while the launcher is locked).
 */
@Composable
private fun BoxScope.RestOverlays(
    warnings: List<String>,
    dragBrightness: Int,
    timersOverDashboard: List<KioTimer>,
    nowMillis: Long,
    color: Color,
    forest: Boolean,
    /** Bright pictures lie below: what is written over them needs a dark plate. */
    onPhotos: Boolean,
    /** Keeps the timers clear of the way to them. */
    timersClear: Modifier,
    onTools: (() -> Unit)?,
) {
    // The shield clock has a lettering of its own; what lies over it is written in it as well.
    val hand = if (forest) ForestType.written(color).copy(color = color.copy(alpha = 0.85f)) else TextStyle.Default
    val inSafeArea = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    val plate = if (onPhotos) Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = PLATE_ALPHA)).padding(horizontal = 16.dp, vertical = 6.dp) else Modifier
    if (warnings.isNotEmpty()) {
        Warnings(warnings, MaterialTheme.typography.titleMedium.merge(hand), color, Modifier.align(Alignment.TopStart).then(inSafeArea))
    }
    if (dragBrightness >= 0) {
        Text(
            "$dragBrightness %",
            style = MaterialTheme.typography.titleLarge.merge(if (forest) ForestType.figures(color) else TextStyle.Default),
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.TopCenter).then(inSafeArea).padding(top = 16.dp).then(plate),
        )
    }
    TimerBoard(
        timers = timersOverDashboard,
        now = nowMillis,
        color = color,
        modifier = Modifier.align(Alignment.BottomCenter).then(inSafeArea).then(timersClear).padding(bottom = 20.dp),
    )
    if (onTools != null) {
        TextButton(onClick = onTools, modifier = Modifier.align(Alignment.BottomEnd).then(inSafeArea).padding(16.dp)) {
            Text(
                stringResource(R.string.clock_tools),
                style = MaterialTheme.typography.titleMedium.merge(hand),
                color = color.copy(alpha = if (onPhotos) 0.9f else 0.6f),
                modifier = plate,
            )
        }
    }
}

@Composable
private fun Warnings(warnings: List<String>, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(
        warnings.joinToString("  ·  "),
        style = style,
        color = color.copy(alpha = 0.85f),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = PLATE_ALPHA))
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}
