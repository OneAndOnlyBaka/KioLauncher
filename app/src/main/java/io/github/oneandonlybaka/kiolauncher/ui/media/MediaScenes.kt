// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import io.github.oneandonlybaka.kiolauncher.ui.cardPadding
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing
import io.github.oneandonlybaka.kiolauncher.ui.lowDisplay
import io.github.oneandonlybaka.kiolauncher.ui.notify.ActionButtons
import io.github.oneandonlybaka.kiolauncher.ui.notify.DismissButton
import io.github.oneandonlybaka.kiolauncher.ui.notify.TitleAndText

private const val SCRIM_ALPHA = 0.7f

/** How much of a wide panel the call may take beside the pictures, and of an upright one below them. */
private const val CALL_PART = 0.45f
private const val CALL_PART_UPRIGHT = 0.56f

/** A message with pictures or streams: these first, then what it says and asks. Takes nearly the whole panel. */
@Composable
fun MediaMessage(
    app: KioApp,
    message: NotifyMessage,
    active: Boolean,
) {
    val media = Gallery.inOrder(listOf(message))
    val tiles = remember(media) { media.map(app.media::tile) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            .clickable(interactionSource = null, indication = null) {}
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
    ) {
        Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            BoxWithConstraints(Modifier.padding(cardPadding())) {
                // Below each other the buttons would leave a low display next to nothing of the pictures.
                if (lowDisplay() && maxWidth > maxHeight) {
                    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        MediaGrid(tiles, active, Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.width(this@BoxWithConstraints.maxWidth * CALL_PART).verticalScroll(rememberScrollState()), Arrangement.spacedBy(cardSpacing())) {
                            Words(app, message)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(cardSpacing())) {
                        MediaGrid(tiles, active, Modifier.weight(1f).fillMaxWidth())
                        Words(app, message)
                    }
                }
            }
        }
    }
}

/** What [message] says and asks. */
@Composable
private fun Words(app: KioApp, message: NotifyMessage) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TitleAndText(message, Modifier.weight(1f))
        DismissButton(message) { app.notifications.dismiss(message) }
    }
    ActionButtons(message) { app.notifications.answer(message, it) }
}

/**
 * A call, with the pictures that belong to it beside it, and below it what Home Assistant asks meanwhile. Without
 * pictures the call stands in the middle.
 */
@Composable
fun CallScene(
    app: KioApp,
    tiles: List<Tile>,
    question: NotifyMessage?,
    active: Boolean,
    call: @Composable () -> Unit,
) {
    val sides: @Composable () -> Unit = {
        call()
        if (question != null) Question(app, question)
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
        if (maxWidth > maxHeight) {
            val width = if (tiles.isEmpty()) maxWidth else maxWidth * CALL_PART
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                if (tiles.isNotEmpty()) MediaGrid(tiles, active, Modifier.weight(1f).fillMaxHeight())
                CallColumn(Modifier.widthIn(max = width), sides)
            }
        } else {
            val height = if (tiles.isEmpty()) maxHeight else maxHeight * CALL_PART_UPRIGHT
            Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                if (tiles.isNotEmpty()) MediaGrid(tiles, active, Modifier.weight(1f).fillMaxWidth())
                CallColumn(Modifier.heightIn(max = height), sides)
            }
        }
    }
}

@Composable
private fun CallColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) { content() }
}

@Composable
fun Question(app: KioApp, message: NotifyMessage) {
    Surface(Modifier.widthIn(max = 620.dp).fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(cardPadding()), verticalArrangement = Arrangement.spacedBy(cardSpacing())) { Words(app, message) }
    }
}
