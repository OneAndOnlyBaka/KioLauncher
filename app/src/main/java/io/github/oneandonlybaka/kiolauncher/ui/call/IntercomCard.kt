// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.oneandonlybaka.kiolauncher.ui.CardAction
import io.github.oneandonlybaka.kiolauncher.ui.CardButtons
import io.github.oneandonlybaka.kiolauncher.ui.CardText
import io.github.oneandonlybaka.kiolauncher.ui.cardPadding
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing
import io.github.oneandonlybaka.kiolauncher.ui.oppositeGap
import io.github.oneandonlybaka.kiolauncher.ui.TileLook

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
        modifier = Modifier.widthIn(max = CALL_CARD_WIDTH).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(cardPadding()), Arrangement.spacedBy(cardSpacing()), Alignment.CenterHorizontally) {
            // In place of the state, so that no button moves under somebody's finger.
            StateLine(doorNote(call) ?: stateLine(call), muted = call.phase == IntercomPhase.Active && call.muted && !call.held)
            // Everybody who listens has a line, however long the names of the others are.
            val alone = call.partners.size == 1
            for (who in call.partners) {
                Text(
                    who.name,
                    style = if (alone) CardText.name else CardText.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = if (alone) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (asking) {
                AskList(
                    rooms.map { room -> CardAction(room.id, room.name, wide = true) { asking = false; does.call(room) } },
                    onCancel = { asking = false },
                )
                return@Column
            }
            notes(call).forEach {
                Text(it, style = CardText.note, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (call.phase == IntercomPhase.Active) MutedNote(call.muted)
            if (canAnswer) for (who in call.partners) Actions(who.id, who.actions) { does.press(call, who, it) }
            Buttons(call, canAnswer, does, onAsk = { asking = true }.takeIf { canAsk })
            call.other?.let { SecondIntercomCall(call, it, canAnswer, does) }
            if (!canAnswer && call.phase != IntercomPhase.Over) {
                LockedNote(ringing = call.phase == IntercomPhase.Ringing || call.other?.phase == IntercomPhase.Ringing, onUnlock)
            }
        }
    }
}

/** What Home Assistant says about a door of [call]; with its name where somebody else is on the line too. */
private fun doorNote(call: IntercomCall): String? {
    val who = call.partners.firstOrNull { it.note != null } ?: return null
    return if (call.partners.size == 1) who.note else "${who.note} · ${who.name}"
}

/** The call behind [call]: who knocks or waits, and what to do about them. */
@Composable
private fun SecondIntercomCall(call: IntercomCall, other: IntercomCall, canAnswer: Boolean, does: IntercomCenter) {
    val knocking = other.phase == IntercomPhase.Ringing
    HorizontalDivider()
    Text(
        stringResource(if (knocking) R.string.call_knocking else R.string.call_holding, other.name),
        style = CardText.state,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (knocking) {
        if (canAnswer) for (who in other.partners) Actions(who.id, who.actions) { does.press(other, who, it) }
        AnswerOrNot(other, canAnswer, does)
    } else if (call.phase == IntercomPhase.Active && canAnswer) {
        CardButtons(
            listOfNotNull(
                swapAction(does::swap),
                if (does.canMerge(call)) CardAction("merge", stringResource(R.string.intercom_merge), "mdi:call-merge", onClick = does::merge) else null,
            ),
            of = idOf(other),
        )
    }
}

/** What tells one call from the next, and stays while it lasts. */
private fun idOf(call: IntercomCall) = call.partners.firstOrNull()?.id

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

/** What Home Assistant sent along with the one called [id]. */
@Composable
private fun Actions(id: String, actions: List<NotifyAction>, onAction: (NotifyAction) -> Unit) = CardButtons(
    actions.map { action -> CardAction(action.id, action.label, look = TileLook.Prominent) { onAction(action) } },
    of = id,
)

/** For a [call] that rings; one that cannot be spoken with is only put away. */
@Composable
private fun AnswerOrNot(call: IntercomCall, canAnswer: Boolean, does: IntercomCenter) = CardButtons(
    if (call.canTalk) listOfNotNull(if (canAnswer) answerAction { does.answer(call) } else null, declineAction { does.decline(call) })
    else listOf(CardAction("dismiss", stringResource(R.string.dismiss), "mdi:close") { does.decline(call) }),
    of = idOf(call),
    gap = oppositeGap(),
)

/** @param onAsk null where nobody can be asked now. */
@Composable
private fun Buttons(call: IntercomCall, canAnswer: Boolean, does: IntercomCenter, onAsk: (() -> Unit)?) {
    if (call.phase == IntercomPhase.Over) return
    if (call.phase == IntercomPhase.Ringing) return AnswerOrNot(call, canAnswer, does)
    val about = idOf(call) to call.phase
    if (call.phase == IntercomPhase.Active) {
        // Also while the sound is still being connected: whoever does not want to be heard must not have to wait for it.
        val microphone = call.sound == TalkSound.Both || call.sound == TalkSound.Connecting
        TalkButtons(
            mute = if (microphone && (canAnswer || !call.muted)) muteAction(call.muted) { does.mute(call, it) } else null,
            hold = if (call.other?.phase != IntercomPhase.Active && (canAnswer || !call.held)) holdAction(call.held) { does.hold(call, it) } else null,
            onAsk = onAsk,
            onHangUp = { does.hangUp(call) },
            of = about,
        )
    } else {
        TalkButtons(mute = null, hold = null, onAsk = null, onHangUp = { does.hangUp(call) }, of = about)
    }
}
