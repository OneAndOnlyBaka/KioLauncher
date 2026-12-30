// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.media

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.media.Pictures
import io.github.oneandonlybaka.kiolauncher.media.Shown
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.media.Trouble
import kotlinx.coroutines.launch

private val GAP = 10.dp

/** Whoever has just turned the pages is not taken back to the first one. */
private const val READING_MS = 10_000L

/** Larger than the panel's own pixels nothing has to be decoded. */
private const val MAX_PIXELS = 1920

/**
 * Pictures and streams beside and below each other, the most important first. What does not fit is on further pages,
 * reached with the arrows or by swiping. Only what is in sight is fetched, and only while [active].
 */
@Composable
fun MediaGrid(tiles: List<Tile>, active: Boolean, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val shape = GridShape.of(tiles.size, maxWidth.value, maxHeight.value)
        val pages = tiles.chunked(shape.places)
        val pager = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()
        var turnedAt by remember { mutableLongStateOf(-READING_MS) }
        LaunchedEffect(pager) {
            pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) turnedAt = SystemClock.elapsedRealtime() }
        }
        // Something came to the front, because Home Assistant saw it move for instance: it is to be seen.
        val front = pages.firstOrNull().orEmpty().map { it.key }.toSet()
        LaunchedEffect(front) {
            if (pager.currentPage > 0 && SystemClock.elapsedRealtime() - turnedAt > READING_MS) pager.animateScrollToPage(0)
        }
        fun turn(by: Int) {
            turnedAt = SystemClock.elapsedRealtime()
            scope.launch { pager.animateScrollToPage((pager.currentPage + by).coerceIn(pages.indices)) }
        }
        Column {
            Box(Modifier.weight(1f)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = GAP) { page ->
                    Page(pages.getOrNull(page).orEmpty(), active)
                }
                if (pager.currentPage > 0) Arrow(stringResource(R.string.pictures_previous), back = true) { turn(-1) }
                if (pager.currentPage < pages.lastIndex) Arrow(stringResource(R.string.pictures_next), back = false) { turn(1) }
            }
            if (pages.size > 1) Dots(pages.size, pager.currentPage)
        }
    }
}

/** The tiles of one page. They keep their place among each other, so that one that moves goes on playing. */
@Composable
private fun Page(tiles: List<Tile>, active: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val shape = GridShape.of(tiles.size.coerceAtLeast(1), maxWidth.value, maxHeight.value)
    val inPlace = tiles.sortedBy { it.key }
    Layout(
        content = { for (tile in inPlace) key(tile.key) { TileView(tile, active) } },
    ) { parts, limits ->
        val gap = GAP.roundToPx()
        val width = ((limits.maxWidth - gap * (shape.columns - 1)) / shape.columns).coerceAtLeast(0)
        val height = ((limits.maxHeight - gap * (shape.rows - 1)) / shape.rows).coerceAtLeast(0)
        val placed = parts.map { it.measure(Constraints.fixed(width, height)) }
        layout(limits.maxWidth, limits.maxHeight) {
            placed.forEachIndexed { index, part ->
                val at = tiles.indexOf(inPlace[index])
                val row = at / shape.columns
                // A row that is not full lies in the middle.
                val free = shape.columns - minOf(shape.columns, tiles.size - row * shape.columns)
                part.placeRelative((at % shape.columns) * (width + gap) + free * (width + gap) / 2, row * (height + gap))
            }
        }
    }
}

@Composable
private fun TileView(tile: Tile, active: Boolean) = BoxWithConstraints(
    Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black),
    contentAlignment = Alignment.Center,
) {
    val context = LocalContext.current
    val longest = maxOf(constraints.maxWidth, constraints.maxHeight).coerceIn(1, MAX_PIXELS)
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var live by remember { mutableStateOf<View?>(null) }
    var playing by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        // Behind another app nobody sees it, and there the message is shown by a window of its own, which would ask the camera a second time.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Pictures.keepShowing(
                onTrouble = {
                    trouble = it
                    picture = null
                },
            ) {
                tile.run(context, longest) { shown ->
                    when (shown) {
                        is Shown.Picture -> picture = shown.bitmap
                        is Shown.Live -> {
                            playing = shown.playing
                            live = shown.view
                        }
                        Shown.LiveEnded -> {
                            live = null
                            playing = false
                        }
                    }
                    if (shown is Shown.Picture || playing) trouble = null
                }
            }
        }
    }
    live?.let { view -> key(view) { AndroidView(factory = { view }, modifier = Modifier.fillMaxSize()) } }
    val still = picture
    when {
        playing -> Unit
        still != null -> Image(still.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize().background(Color.Black), contentScale = ContentScale.Fit)
        trouble != null -> Box(Modifier.fillMaxSize().background(Color.Black).padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(
                    when (trouble) {
                        Trouble.Unusable -> R.string.pictures_unusable
                        Trouble.NoAccess -> R.string.pictures_no_access
                        Trouble.CameraRefuses -> R.string.door_camera_refused
                        else -> R.string.pictures_none
                    },
                ),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        else -> CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f))
    }
    if (tile.label.isNotEmpty()) {
        Text(
            tile.label,
            Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    // Lies above the stream's view, which would otherwise keep the swipe to itself.
    Box(Modifier.fillMaxSize().pointerInput(Unit) {})
}

@Composable
private fun BoxScope.Arrow(description: String, back: Boolean, onClick: () -> Unit) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(
        Modifier
            .align(if (back) Alignment.CenterStart else Alignment.CenterEnd)
            .padding(8.dp)
            .size(64.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(20.dp),
    ) {
        val (from, to) = if (back != mirrored) size.width * 0.7f to size.width * 0.25f else size.width * 0.3f to size.width * 0.75f
        val tip = Offset(to, size.height / 2)
        for (y in listOf(0f, size.height)) drawLine(Color.White, Offset(from, y), tip, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** Which of the pages this is. */
@Composable
private fun Dots(count: Int, current: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        repeat(count) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = if (it == current) 1f else 0.35f)))
        }
    }
}
