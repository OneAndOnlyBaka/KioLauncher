// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.sip.CallPhase
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCall
import io.github.oneandonlybaka.kiolauncher.sip.Transfer
import io.github.oneandonlybaka.kiolauncher.ui.CardAction
import io.github.oneandonlybaka.kiolauncher.ui.CardButtons
import io.github.oneandonlybaka.kiolauncher.ui.CardText
import io.github.oneandonlybaka.kiolauncher.ui.cardPadding
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing
import io.github.oneandonlybaka.kiolauncher.ui.lowDisplay
import io.github.oneandonlybaka.kiolauncher.ui.END_GAP
import io.github.oneandonlybaka.kiolauncher.ui.oppositeGap
import io.github.oneandonlybaka.kiolauncher.ui.TileLook
import java.util.Locale
import kotlinx.coroutines.delay

internal val CALL_CARD_WIDTH = 620.dp

/** Of a longer list the rest is scrolled to. */
private val LIST_HEIGHT = 320.dp

/** How many people to choose from and how many door buttons the card has room for. */
private const val MAX_TARGETS = 8
private const val MAX_DOORS = 6

/**
 * The call there is: who it is, and large buttons for what can be done about it. Below it, if
 * there is one, the second call that knocks or waits on hold. [canAnswer] is
 * false where the panel is locked and calls may not be taken without the pattern; hanging up and
 * turning a caller away is always possible, so that the ringing can be stopped. What opens a door or the
 * microphone again waits for the pattern as well. [canCall]: somebody else can be called from here now. [onUnlock] asks for the
 * pattern, which the card would otherwise cover; null where that cannot be done.
 */
@Composable
fun CallCard(
    call: PhoneCall?,
    canAnswer: Boolean,
    canCall: Boolean,
    /** The door intercoms; the buttons of one are shown while speaking with it. */
    doors: List<DoorStation>,
    /** Whom a second call can go to while the first waits on hold. */
    targets: List<CallTarget>,
    onAnswer: () -> Unit,
    onHangUp: () -> Unit,
    /** Turns away the caller who knocks. */
    onDecline: () -> Unit,
    onHold: (Boolean) -> Unit,
    onSwap: () -> Unit,
    onDial: (String) -> Unit,
    /** Hands this call on to a number, and joins it with the one on hold; null where the telephone app cannot. */
    onTransfer: ((String) -> Unit)?,
    onConnect: (() -> Unit)?,
    onDoor: (DoorStation, DoorButton) -> Unit,
    onMute: (Boolean) -> Unit,
    onUnlock: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (call == null) return
    val door = DoorStation.of(call, doors)
    val other = call.other
    val doorName = stringResource(R.string.call_door_station)
    // Choosing whom to ask while this call waits, or who gets it: the card shows the list in place of its buttons.
    var choosing by remember { mutableStateOf<Choosing?>(null) }
    val running = call.transfer == Transfer.Running
    if (call.phase != CallPhase.Active || other != null || !canCall || running) choosing = null
    Surface(
        modifier = modifier.widthIn(max = CALL_CARD_WIDTH).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(cardPadding()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(cardSpacing())) {
            CallHeadline(call, shownName(call, doors, doorName))
            val others = otherTargets(call, doors, doorName, targets)
            choosing?.let { what ->
                Text(
                    stringResource(if (what == Choosing.Ask) R.string.call_consult else R.string.call_transfer),
                    style = CardText.title,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TargetList(
                    targets = others,
                    onChoose = {
                        choosing = null
                        if (what == Choosing.Ask) onDial(it) else onTransfer?.invoke(it)
                    },
                    onCancel = { choosing = null },
                )
                return@Column
            }
            TransferNote(call.transfer)
            if (call.phase == CallPhase.Active) MutedNote(call.muted)
            if (canAnswer && call.phase == CallPhase.Active && !call.held && !running && door != null) {
                val buttons = remember(door) { door.doorButtons }
                if (buttons.isNotEmpty()) DoorButtons(call.since, buttons) { onDoor(door, it) }
            }
            val canPass = canCall && call.phase == CallPhase.Active && other == null && !running && others.isNotEmpty()
            CallButtons(
                call = call,
                canAnswer = canAnswer,
                onAsk = { choosing = Choosing.Ask }.takeIf { canPass && !call.held },
                onTransfer = { choosing = Choosing.Transfer }.takeIf { canPass && onTransfer != null },
                onAnswer = onAnswer,
                onMute = onMute,
                onHold = onHold,
                onHangUp = onHangUp,
            )
            if (other != null) {
                SecondCall(
                    of = other.number to other.since,
                    name = shownName(other, doors, doorName),
                    knocking = other.phase == CallPhase.Ringing,
                    canAnswer = canAnswer,
                    canSwap = call.phase == CallPhase.Active && !running,
                    onConnect = onConnect.takeIf { canCall },
                    onAnswer = onAnswer,
                    onDecline = onDecline,
                    onSwap = onSwap,
                )
            }
            if (!canAnswer) LockedNote(ringing = call.phase == CallPhase.Ringing || other?.phase == CallPhase.Ringing, onUnlock)
        }
    }
}

/** What to call the other side: the intercom by its own name where it gives only its number. */
private fun shownName(who: PhoneCall, doors: List<DoorStation>, doorName: String): String {
    val door = DoorStation.of(who, doors)?.takeIf { it.dial.isNotEmpty() } ?: return who.name
    // A name given to it here says more than whatever the telephone system calls it.
    return door.name.ifEmpty { if (who.name == who.number) doorName else who.name }
}

private enum class Choosing { Ask, Transfer }

/** That the call is being handed on, or could not be. */
@Composable
private fun TransferNote(transfer: Transfer) {
    if (transfer == Transfer.None) return
    Text(
        stringResource(if (transfer == Transfer.Running) R.string.call_transferring else R.string.call_transfer_failed),
        style = CardText.state,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

/** Whom a second call or this one can go to: the doors first, and nobody who is on the line already. */
private fun otherTargets(call: PhoneCall, doors: List<DoorStation>, doorName: String, targets: List<CallTarget>): List<CallTarget> {
    val here = DoorStation.of(call, doors)
    val stations = doors.filter { it != here && it.dial.isNotEmpty() }.map { CallTarget(it.name.ifEmpty { doorName }, it.dial) }
    return stations + targets.filter { it.number != call.number }.take(MAX_TARGETS)
}

/** What the call is doing, who it is and, where that says more, the number. */
@Composable
private fun CallHeadline(call: PhoneCall, name: String) {
    StateLine(
        when (call.phase) {
            CallPhase.Ringing -> stringResource(R.string.call_incoming)
            CallPhase.Dialing -> stringResource(R.string.call_dialing)
            CallPhase.Active -> stringResource(if (call.held) R.string.call_on_hold else R.string.call_active, elapsed(call.since))
        },
        muted = call.phase == CallPhase.Active && call.muted && !call.held,
    )
    Text(
        name.ifBlank { stringResource(R.string.call_unknown) },
        style = CardText.name,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (call.number.isNotBlank() && call.number != call.name) {
        Text(call.number, style = CardText.state, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The people to choose from, in place of the card's buttons. */
@Composable
private fun TargetList(targets: List<CallTarget>, onChoose: (String) -> Unit, onCancel: () -> Unit) =
    AskList(targets.map { target -> CardAction("${target.name}=${target.number}", target.name, wide = true) { onChoose(target.number) } }, onCancel)

/** Whom to ask, one below the other, and the way back. */
@Composable
internal fun AskList(people: List<CardAction>, onCancel: () -> Unit) {
    Column(Modifier.heightIn(max = LIST_HEIGHT).verticalScroll(rememberScrollState())) { CardButtons(people, of = null) }
    CardButtons(listOf(CardAction("cancel", stringResource(R.string.cancel), "mdi:close", wide = true, onClick = onCancel)), of = null, Modifier.padding(top = END_GAP))
}

/** The buttons that send key tones to the door intercom. */
@Composable
private fun DoorButtons(of: Any, doors: List<DoorButton>, onDoor: (DoorButton) -> Unit) = CardButtons(
    doors.take(MAX_DOORS).map { door -> CardAction(door.name, door.name, look = TileLook.Prominent) { onDoor(door) } },
    of = of,
)

/** Answer, mute, hold, ask somebody and hang up, as far as the call's state allows each. */
@Composable
private fun CallButtons(
    call: PhoneCall,
    canAnswer: Boolean,
    onAsk: (() -> Unit)?,
    onTransfer: (() -> Unit)?,
    onAnswer: () -> Unit,
    onMute: (Boolean) -> Unit,
    onHold: (Boolean) -> Unit,
    onHangUp: () -> Unit,
) {
    val about = call.number to call.phase
    if (call.phase == CallPhase.Ringing) {
        CardButtons(listOfNotNull(if (canAnswer) answerAction(onAnswer) else null, declineAction(onHangUp)), of = about, gap = oppositeGap())
        return
    }
    val active = call.phase == CallPhase.Active
    TalkButtons(
        mute = if (active && (canAnswer || !call.muted)) muteAction(call.muted, onMute) else null,
        hold = if (active && call.other == null && (canAnswer || !call.held)) holdAction(call.held, onHold) else null,
        onAsk = onAsk,
        onTransfer = onTransfer,
        onHangUp = onHangUp,
        of = about,
    )
}

/**
 * What can be done during a conversation. Hanging up comes last, away from the others. On a low display there is no
 * room for that many rows: it stands beside the microphone there, where it is seen without scrolling.
 */
@Composable
internal fun TalkButtons(mute: CardAction?, hold: CardAction?, onAsk: (() -> Unit)?, onHangUp: () -> Unit, of: Any?, onTransfer: (() -> Unit)? = null) {
    val low = lowDisplay()
    // Side by side where there are both, across the card where one stands alone.
    val ask = onAsk?.let { askAction(wide = !low && onTransfer == null, it) }
    val transfer = onTransfer?.let { CardAction("transfer", stringResource(R.string.call_transfer), "mdi:phone-forward", wide = !low && onAsk == null, onClick = it) }
    if (low) {
        CardButtons(listOfNotNull(mute, hangUpAction(wide = false, onHangUp)), of = of, gap = oppositeGap())
        CardButtons(listOfNotNull(hold, ask, transfer), of = of)
    } else {
        CardButtons(listOfNotNull(mute, hold, ask, transfer), of = of)
        CardButtons(listOf(hangUpAction(wide = true, onHangUp)), of = of, Modifier.padding(top = END_GAP))
    }
}

@Composable
internal fun answerAction(onClick: () -> Unit) = CardAction("answer", stringResource(R.string.call_answer), "mdi:phone", TileLook.Answer, onClick = onClick)

@Composable
internal fun declineAction(onClick: () -> Unit) = CardAction("decline", stringResource(R.string.call_decline), "mdi:phone-hangup", TileLook.End, onClick = onClick)

@Composable
private fun hangUpAction(wide: Boolean, onClick: () -> Unit) =
    CardAction("hang up", stringResource(R.string.call_hang_up), "mdi:phone-hangup", TileLook.End, wide = wide, onClick = onClick)

/** While the microphone is off, the button is lit: that must not be forgotten. */
@Composable
internal fun muteAction(muted: Boolean, onMute: (Boolean) -> Unit) = CardAction(
    "mute",
    stringResource(if (muted) R.string.call_unmute else R.string.call_mute),
    if (muted) "mdi:microphone-off" else "mdi:microphone",
    if (muted) TileLook.Lit else TileLook.Plain,
) { onMute(!muted) }

@Composable
internal fun holdAction(held: Boolean, onHold: (Boolean) -> Unit) = CardAction(
    "hold",
    stringResource(if (held) R.string.call_resume else R.string.call_hold),
    if (held) "mdi:play" else "mdi:pause",
) { onHold(!held) }

@Composable
private fun askAction(wide: Boolean, onClick: () -> Unit) = CardAction("ask", stringResource(R.string.call_consult), "mdi:account-voice", wide = wide, onClick = onClick)

@Composable
internal fun swapAction(onClick: () -> Unit) = CardAction("swap", stringResource(R.string.call_swap), "mdi:swap-horizontal", TileLook.Prominent, onClick = onClick)

/** What a call is doing. On a low display that the microphone is off is said here, see [MutedNote]. */
@Composable
internal fun StateLine(text: String, muted: Boolean) {
    val instead = muted && lowDisplay()
    Text(
        if (instead) stringResource(R.string.call_muted) else text,
        style = CardText.state,
        color = if (instead) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Keeps its place while the microphone is on: the buttons below must not move when one of them is touched. A low
 * display has no line to spare for that.
 */
@Composable
internal fun MutedNote(muted: Boolean) {
    if (lowDisplay()) return
    Text(
        if (muted) stringResource(R.string.call_muted) else "",
        style = CardText.state,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

/** The second call: who knocks or waits on hold, and what to do about them. */
@Composable
private fun SecondCall(
    of: Any,
    name: String,
    knocking: Boolean,
    canAnswer: Boolean,
    canSwap: Boolean,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onSwap: () -> Unit,
    onConnect: (() -> Unit)?,
) {
    HorizontalDivider()
    Text(
        stringResource(if (knocking) R.string.call_knocking else R.string.call_holding, name.ifBlank { stringResource(R.string.call_unknown) }),
        style = CardText.state,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (knocking) {
        CardButtons(listOfNotNull(if (canAnswer) answerAction(onAnswer) else null, declineAction(onDecline)), of = of, gap = oppositeGap())
    } else if (canSwap && canAnswer) {
        val connect = onConnect?.let { CardAction("connect", stringResource(R.string.call_connect), "mdi:call-merge", onClick = it) }
        CardButtons(listOfNotNull(swapAction(onSwap), connect), of = of)
    }
}

/** Why a locked panel offers less, and the way to the pattern. */
@Composable
internal fun LockedNote(ringing: Boolean, onUnlock: (() -> Unit)?) {
    if (ringing) {
        Text(
            stringResource(R.string.call_locked),
            style = CardText.note,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    if (onUnlock != null) CardButtons(listOf(CardAction("unlock", stringResource(R.string.unlock), "mdi:lock-open-variant", wide = true, onClick = onUnlock)), of = null)
}

/** How long the call has lasted, counting on by itself. */
@Composable
internal fun elapsed(since: Long): String {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(since) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(SECOND_MS)
        }
    }
    val seconds = ((now - since) / SECOND_MS).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}

private const val SECOND_MS = 1000L
private const val SECONDS_PER_MINUTE = 60
