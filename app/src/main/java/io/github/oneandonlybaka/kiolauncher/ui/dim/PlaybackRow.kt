// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dim

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.music.Playback
import io.github.oneandonlybaka.kiolauncher.music.PlaybackCommand
import io.github.oneandonlybaka.kiolauncher.music.PlaybackControl

/** What plays on the tablet, with buttons to pause it and to skip; nothing while nothing plays. */
@Composable
fun PlaybackRow(control: PlaybackControl) {
    val current by control.current.collectAsStateWithLifecycle()
    val playback = current ?: return
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Description(playback, Modifier.weight(1f))
        // Forward points to the right on every player, also where text runs from right to left.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row {
                val toggle = if (playback.playing) PlaybackCommand.Pause else PlaybackCommand.Play
                for (command in listOf(PlaybackCommand.Previous, toggle, PlaybackCommand.Next)) {
                    CommandButton(command, enabled = command in playback.commands) { control.send(playback, command) }
                }
            }
        }
    }
}

@Composable
private fun Description(playback: Playback, modifier: Modifier) {
    Column(modifier) {
        Text(
            playback.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOf(playback.artist, playback.source).filter { it.isNotEmpty() && it != playback.title }.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CommandButton(command: PlaybackCommand, enabled: Boolean, onClick: () -> Unit) {
    val name = stringResource(nameOf(command))
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp).semantics { contentDescription = name }) {
        val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
        Canvas(Modifier.size(24.dp)) { drawCommand(command, color) }
    }
}

@StringRes
private fun nameOf(command: PlaybackCommand): Int = when (command) {
    PlaybackCommand.Play -> R.string.media_play
    PlaybackCommand.Pause -> R.string.media_pause
    PlaybackCommand.Next -> R.string.media_next
    PlaybackCommand.Previous -> R.string.media_previous
}

private fun DrawScope.drawCommand(command: PlaybackCommand, color: Color) {
    val w = size.width
    val h = size.height
    fun triangle(back: Float, tip: Float) = drawPath(
        Path().apply {
            moveTo(w * back, h * 0.12f)
            lineTo(w * tip, h * 0.5f)
            lineTo(w * back, h * 0.88f)
            close()
        },
        color,
    )
    fun bar(left: Float, width: Float) = drawRect(color, Offset(w * left, h * 0.12f), Size(w * width, h * 0.76f))
    when (command) {
        PlaybackCommand.Play -> triangle(back = 0.2f, tip = 0.9f)
        PlaybackCommand.Pause -> {
            bar(left = 0.2f, width = 0.2f)
            bar(left = 0.6f, width = 0.2f)
        }
        PlaybackCommand.Next -> {
            triangle(back = 0.12f, tip = 0.72f)
            bar(left = 0.74f, width = 0.14f)
        }
        PlaybackCommand.Previous -> {
            triangle(back = 0.88f, tip = 0.28f)
            bar(left = 0.12f, width = 0.14f)
        }
    }
}
