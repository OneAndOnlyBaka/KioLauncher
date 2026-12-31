// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.intercom.EndReason
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCall
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCenter
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomPhase
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomTarget
import io.github.oneandonlybaka.kiolauncher.intercom.TalkSound
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.Media
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction

/**
 * What is seen with [call]: first the doors, before the conversation without their sound, then with the picture that comes
 * with it; after them whatever else Home Assistant sent along. Of a second call only the name is seen.
 */
@Composable
fun intercomTiles(app: KioApp, call: IntercomCall?): List<Tile> {
    if (call == null || call.phase == IntercomPhase.Over) return emptyList()
    val active = call.phase == IntercomPhase.Active
    val doors = call.partners.mapNotNull { who ->
        val camera = who.camera ?: return@mapNotNull null
        val talking = active && who.sound != TalkSound.None
        key(who.connection) {
            remember(who.name, camera, talking) {
                if (talking) app.line.tile(who) else app.media.tile(Media(Media.Kind.Camera, camera, who.name))
            }
        }
    }
    val cameras = call.partners.mapNotNull { it.camera }
    return doors + remember(cameras, call.media) { Gallery.beside(cameras, call.media).map(app.media::tile) }
}

/**
 * What is shown of the intercom while there is a call by [telephone]: that one goes first, but as long as the
 * microphone is open for the intercom, it must be seen and possible to end it.
 */
fun besideTelephone(call: IntercomCall?, telephone: Boolean): IntercomCall? = call.takeIf { !telephone || it?.phase == IntercomPhase.Active }

/**
 * The card of [call] with everything on it wired to the intercom. [canCall]: somebody else can be called from here now.
 * [onUnlock] brings up the pattern on a locked panel.
 */
@Composable
fun WiredIntercomCard(app: KioApp, call: IntercomCall?, canAnswer: Boolean, canCall: Boolean, onUnlock: (() -> Unit)? = null) {
    if (call == null) return
    val targets by app.intercom.targets.collectAsStateWithLifecycle()
    IntercomCard(
        call = call,
        canAnswer = canAnswer,
        // Nobody who is in the conversation already.
        rooms = if (canCall) targets.filter { room -> call.partners.none { it.peer == room.id } } else emptyList(),
        does = app.intercom,
        onUnlock = onUnlock,
    )
}

/**
 * Who rings or is spoken with, the buttons Home Assistant sent along, and what can be done about the call; below it the
 * second call, if there is one. [canAnswer] is false where the panel is locked and calls may not be taken without the
 * pattern; the buttons wait for it as well.
 */
@Composable
private fun IntercomCard(call: IntercomCall, canAnswer: Boolean, rooms: List<IntercomTarget>, does: IntercomCenter, onUnlock: (() -> Unit)?) {
    // Choosing whom to ask while this call waits: the card shows the list in place of its buttons.
    var asking by remember { mutableStateOf(false) }
    val canAsk = call.phase == IntercomPhase.Active && call.other == null && rooms.isNotEmpty()
    if (!canAsk) asking = false
    Surface(
        modifier = Modifier.widthIn(max = 620.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(28.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Text(stateLine(call), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Everybody who listens has a line, however long the names of the others are.
            val alone = call.partners.size == 1
            for (who in call.partners) {
                Text(
                    who.name,
                    style = if (alone) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = if (alone) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (asking) {
                Rooms(rooms, onRoom = { asking = false; does.call(it) }, onCancel = { asking = false })
                return@Column
            }
            notes(call).forEach {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (canAnswer) for (who in call.partners) Actions(who.actions) { does.press(call, who, it) }
            Buttons(call, canAnswer, does)
            if (canAsk) {
                TextButton(onClick = { asking = true }) { Text(stringResource(R.string.call_consult), style = MaterialTheme.typography.titleMedium) }
            }
            call.other?.let { SecondIntercomCall(call, it, canAnswer, does) }
            if (!canAnswer && call.phase != IntercomPhase.Over) {
                LockedNote(ringing = call.phase == IntercomPhase.Ringing || call.other?.phase == IntercomPhase.Ringing, onUnlock)
            }
        }
    }
}

/** Who can be asked, in place of the card's buttons. */
@Composable
private fun Rooms(rooms: List<IntercomTarget>, onRoom: (IntercomTarget) -> Unit, onCancel: () -> Unit) {
    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        for (room in rooms) {
            FilledTonalButton(onClick = { onRoom(room) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) { NameLabel(room.name) }
        }
    }
    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
}

/** The call behind [call]: who knocks or waits, and what to do about them. */
@Composable
private fun SecondIntercomCall(call: IntercomCall, other: IntercomCall, canAnswer: Boolean, does: IntercomCenter) {
    val knocking = other.phase == IntercomPhase.Ringing
    HorizontalDivider()
    Text(
        stringResource(if (knocking) R.string.call_knocking else R.string.call_holding, other.name),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    val small = Modifier.heightIn(min = 64.dp)
    if (knocking) {
        if (canAnswer) for (who in other.partners) Actions(who.actions) { does.press(other, who, it) }
        ButtonRow {
            if (canAnswer && other.canTalk) AnswerButton({ does.answer(other) }, small)
            FilledTonalButton(onClick = { does.decline(other) }, modifier = small) {
                ButtonLabel(stringResource(if (other.canTalk) R.string.call_decline else R.string.dismiss))
            }
        }
    } else if (call.phase == IntercomPhase.Active) {
        ButtonRow {
            if (canAnswer) Button(onClick = does::swap, modifier = small) { ButtonLabel(stringResource(R.string.call_swap)) }
            if (canAnswer && does.canMerge(call)) FilledTonalButton(onClick = does::merge, modifier = small) { ButtonLabel(stringResource(R.string.intercom_merge)) }
        }
    }
}

/** Large buttons side by side, or below each other where long words leave no room for that. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ButtonRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun stateLine(call: IntercomCall): String = when (call.phase) {
    IntercomPhase.Ringing -> stringResource(R.string.call_incoming)
    IntercomPhase.Dialing -> stringResource(R.string.call_dialing)
    IntercomPhase.Active ->
        if (call.sound == TalkSound.Connecting) stringResource(R.string.intercom_connecting)
        else stringResource(if (call.held) R.string.call_on_hold else R.string.call_active, elapsed(call.since))
    IntercomPhase.Over -> stringResource(
        when (call.end) {
            EndReason.Busy -> R.string.intercom_busy
            EndReason.Declined -> R.string.intercom_declined
            EndReason.Failed -> R.string.intercom_failed
            else -> R.string.intercom_unanswered
        },
    )
}

/** Said where less is to be had than a conversation, and by whom if there are several. */
@Composable
private fun notes(call: IntercomCall): List<String> {
    if (call.phase != IntercomPhase.Active) return emptyList()
    return call.partners.mapNotNull { who ->
        val note = when {
            who.away -> R.string.intercom_away
            who.sound == TalkSound.ListenOnly -> R.string.intercom_listen_only
            who.sound == TalkSound.None -> R.string.intercom_no_sound
            who.sound == TalkSound.Connecting && call.sound != TalkSound.Connecting -> R.string.intercom_connecting
            else -> return@mapNotNull null
        }
        val text = stringResource(note)
        if (call.partners.size == 1) text else "${who.name}: $text"
    }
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
private fun Buttons(call: IntercomCall, canAnswer: Boolean, does: IntercomCenter) {
    val tall = Modifier.heightIn(min = 72.dp)
    val red = ButtonDefaults.buttonColors(containerColor = HangUpRed, contentColor = Color.White)
    ButtonRow {
        when (call.phase) {
            IntercomPhase.Ringing -> {
                if (canAnswer && call.canTalk) AnswerButton({ does.answer(call) }, tall)
                if (call.canTalk) Button(onClick = { does.decline(call) }, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_decline)) }
                else FilledTonalButton(onClick = { does.decline(call) }, modifier = tall) { ButtonLabel(stringResource(R.string.dismiss)) }
            }
            IntercomPhase.Active -> {
                if (call.sound == TalkSound.Both && !call.held && (canAnswer || !call.muted)) {
                    FilledTonalButton(onClick = { does.mute(call, !call.muted) }, modifier = tall) {
                        ButtonLabel(stringResource(if (call.muted) R.string.call_unmute else R.string.call_mute))
                    }
                }
                if (call.other?.phase != IntercomPhase.Active && (canAnswer || !call.held)) {
                    FilledTonalButton(onClick = { does.hold(call, !call.held) }, modifier = tall) {
                        ButtonLabel(stringResource(if (call.held) R.string.call_resume else R.string.call_hold))
                    }
                }
                Button(onClick = { does.hangUp(call) }, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_hang_up)) }
            }
            IntercomPhase.Dialing -> Button(onClick = { does.hangUp(call) }, modifier = tall, colors = red) { ButtonLabel(stringResource(R.string.call_hang_up)) }
            IntercomPhase.Over -> Unit
        }
    }
}
