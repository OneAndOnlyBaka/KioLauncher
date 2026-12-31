// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.intercom.EndReason
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCall
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomPhase
import io.github.oneandonlybaka.kiolauncher.intercom.TalkSound
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.Media
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction

/**
 * What is seen with [call]: first the camera of the door, alone and without its sound, then with the picture that comes
 * with the conversation; after it whatever else Home Assistant sent along.
 */
@Composable
fun intercomTiles(app: KioApp, call: IntercomCall?): List<Tile> {
    if (call == null || call.phase == IntercomPhase.Over) return emptyList()
    val talking = call.phase == IntercomPhase.Active && call.sound != TalkSound.None
    val door = remember(call.id, call.camera, call.name, talking) {
        val camera = call.camera
        when {
            camera == null -> emptyList()
            talking -> listOf(app.line.tile(call.id, call.name))
            else -> listOf(app.media.tile(Media(Media.Kind.Camera, camera, call.name)))
        }
    }
    return door + remember(call.camera, call.media) { Gallery.beside(call.camera, call.media).map(app.media::tile) }
}

/**
 * What is shown of the intercom while there is a call by [telephone]: that one goes first, but as long as the
 * microphone is open for the intercom, it must be seen and possible to end it.
 */
fun besideTelephone(call: IntercomCall?, telephone: Boolean): IntercomCall? = call.takeIf { !telephone || it?.phase == IntercomPhase.Active }

/** The card of [call] with everything on it wired to the intercom. */
@Composable
fun WiredIntercomCard(app: KioApp, call: IntercomCall?, canAnswer: Boolean) {
    if (call == null) return
    IntercomCard(
        call = call,
        canAnswer = canAnswer,
        onAnswer = { app.intercom.answer(call) },
        onDecline = { app.intercom.decline(call) },
        onHangUp = { app.intercom.hangUp(call) },
        onMute = app.intercom::mute,
        onAction = { app.intercom.press(call, it) },
    )
}

/**
 * Who rings or is spoken with, the buttons Home Assistant sent along, and what can be done about the call. [canAnswer]
 * is false where the panel is locked and calls may not be taken without the pattern; the buttons wait for it as well.
 */
@Composable
private fun IntercomCard(
    call: IntercomCall,
    canAnswer: Boolean,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onMute: (Boolean) -> Unit,
    onAction: (NotifyAction) -> Unit,
) {
    Surface(
        modifier = Modifier.widthIn(max = 620.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(28.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Text(stateLine(call), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                call.name,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            soundNote(call)?.let {
                Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (canAnswer) Actions(call.actions, onAction)
            Buttons(call, canAnswer, onAnswer, onDecline, onHangUp, onMute)
            if (call.phase == IntercomPhase.Ringing && !canAnswer) {
                Text(stringResource(R.string.call_locked), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun stateLine(call: IntercomCall): String = when (call.phase) {
    IntercomPhase.Ringing -> stringResource(R.string.call_incoming)
    IntercomPhase.Dialing -> stringResource(R.string.call_dialing)
    IntercomPhase.Active ->
        if (call.sound == TalkSound.Connecting) stringResource(R.string.intercom_connecting) else stringResource(R.string.call_active, elapsed(call.since))
    IntercomPhase.Over -> stringResource(
        when (call.end) {
            EndReason.Busy -> R.string.intercom_busy
            EndReason.Declined -> R.string.intercom_declined
            EndReason.Failed -> R.string.intercom_failed
            else -> R.string.intercom_unanswered
        },
    )
}

/** Said where less is to be had than a conversation. */
private fun soundNote(call: IntercomCall): Int? = when {
    call.phase != IntercomPhase.Active -> null
    call.sound == TalkSound.ListenOnly -> R.string.intercom_listen_only
    call.sound == TalkSound.None -> R.string.intercom_no_sound
    else -> null
}

@Composable
private fun Actions(actions: List<NotifyAction>, onAction: (NotifyAction) -> Unit) {
    // Two to a row, so that long names stay readable.
    for (pair in actions.chunked(2)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            for (action in pair) {
                Button(onClick = { onAction(action) }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { NameLabel(action.label) }
            }
        }
    }
}

@Composable
private fun Buttons(
    call: IntercomCall,
    canAnswer: Boolean,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onMute: (Boolean) -> Unit,
) {
    val tall = Modifier.heightIn(min = 72.dp)
    val red = ButtonDefaults.buttonColors(containerColor = HangUpRed, contentColor = Color.White)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        when (call.phase) {
            IntercomPhase.Ringing -> {
                if (canAnswer && call.canTalk) AnswerButton(onAnswer, tall)
                if (call.canTalk) Button(onClick = onDecline, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_decline)) }
                else FilledTonalButton(onClick = onDecline, modifier = tall) { ButtonLabel(stringResource(R.string.dismiss)) }
            }
            IntercomPhase.Active -> {
                if (call.sound == TalkSound.Both) {
                    FilledTonalButton(onClick = { onMute(!call.muted) }, modifier = tall) {
                        ButtonLabel(stringResource(if (call.muted) R.string.call_unmute else R.string.call_mute))
                    }
                }
                Button(onClick = onHangUp, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_hang_up)) }
            }
            IntercomPhase.Dialing -> Button(onClick = onHangUp, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_hang_up)) }
            IntercomPhase.Over -> Unit
        }
    }
}
