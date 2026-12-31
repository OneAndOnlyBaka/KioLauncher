// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.sip.CallPhase
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCall
import java.util.Locale
import kotlinx.coroutines.delay

private val AnswerGreen = Color(0xFF2E9E5B)
internal val HangUpRed = Color(0xFFC6392F)

/** How many people to ask and how many door buttons the card has room for. */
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
    /** Buttons that send key tones to the door intercom, and its number: shown while speaking with it. */
    doors: List<DoorButton>,
    doorNumber: String,
    /** Whom a second call can go to while the first waits on hold. */
    targets: List<CallTarget>,
    onAnswer: () -> Unit,
    onHangUp: () -> Unit,
    /** Turns away the caller who knocks. */
    onDecline: () -> Unit,
    onHold: (Boolean) -> Unit,
    onSwap: () -> Unit,
    onDial: (String) -> Unit,
    onDoor: (DoorButton) -> Unit,
    onMute: (Boolean) -> Unit,
    onUnlock: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (call == null) return
    val fromDoor = call.isDoor(doorNumber)
    val other = call.other
    val doorName = stringResource(R.string.call_door_station)
    // Choosing whom to ask while this call waits: the card shows the list in place of its buttons.
    var asking by remember { mutableStateOf(false) }
    if (call.phase != CallPhase.Active || other != null || !canCall) asking = false
    Surface(
        modifier = modifier.widthIn(max = 620.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CallHeadline(call, shownName(call, doorNumber, doorName))
            if (asking) {
                ConsultList(
                    targets = consultTargets(call, doorNumber, doorName, targets),
                    onDial = {
                        asking = false
                        onDial(it)
                    },
                    onCancel = { asking = false },
                )
                return@Column
            }
            if (canAnswer && call.phase == CallPhase.Active && !call.held && fromDoor && doors.isNotEmpty()) DoorButtons(doors, onDoor)
            CallButtons(call = call, canAnswer = canAnswer, onAnswer = onAnswer, onMute = onMute, onHold = onHold, onHangUp = onHangUp)
            if (canCall && call.phase == CallPhase.Active && other == null && !call.held && (targets.isNotEmpty() || doorNumber.isNotBlank())) {
                TextButton(onClick = { asking = true }) { Text(stringResource(R.string.call_consult), style = MaterialTheme.typography.titleMedium) }
            }
            if (other != null) {
                SecondCall(
                    name = shownName(other, doorNumber, doorName),
                    knocking = other.phase == CallPhase.Ringing,
                    canAnswer = canAnswer,
                    canSwap = call.phase == CallPhase.Active,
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
private fun shownName(who: PhoneCall, doorNumber: String, doorName: String) = when {
    doorNumber.isNotBlank() && who.number == doorNumber && who.name == who.number -> doorName
    else -> who.name
}

/** Whom a second call can go to while [call] waits: the intercom first, and nobody who is on the line already. */
private fun consultTargets(call: PhoneCall, doorNumber: String, doorName: String, targets: List<CallTarget>): List<CallTarget> {
    val door = if (doorNumber.isNotBlank() && call.number != doorNumber) listOf(CallTarget(doorName, doorNumber)) else emptyList()
    return (door + targets.filter { it.number != call.number }).take(MAX_TARGETS)
}

/** What the call is doing, who it is and, where that says more, the number. */
@Composable
private fun CallHeadline(call: PhoneCall, name: String) {
    Text(
        when (call.phase) {
            CallPhase.Ringing -> stringResource(R.string.call_incoming)
            CallPhase.Dialing -> stringResource(R.string.call_dialing)
            CallPhase.Active -> stringResource(if (call.held) R.string.call_on_hold else R.string.call_active, elapsed(call.since))
        },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        name.ifBlank { stringResource(R.string.call_unknown) },
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (call.number.isNotBlank() && call.number != call.name) {
        Text(call.number, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The people a second call can go to, in place of the card's buttons. */
@Composable
private fun ConsultList(targets: List<CallTarget>, onDial: (String) -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (target in targets) {
            FilledTonalButton(onClick = { onDial(target.number) }, modifier = Modifier.fillMaxWidth().height(60.dp)) {
                NameLabel(target.name)
            }
        }
    }
    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
}

/** The buttons that send key tones to the door intercom. */
@Composable
private fun DoorButtons(doors: List<DoorButton>, onDoor: (DoorButton) -> Unit) {
    // Two to a row, so that long names stay readable.
    for (pair in doors.take(MAX_DOORS).chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (door in pair) {
                Button(onClick = { onDoor(door) }, modifier = Modifier.height(72.dp)) { NameLabel(door.name) }
            }
        }
    }
}

/** Answer, mute, hold and hang up, as far as the call's state allows each. */
@Composable
private fun CallButtons(
    call: PhoneCall,
    canAnswer: Boolean,
    onAnswer: () -> Unit,
    onMute: (Boolean) -> Unit,
    onHold: (Boolean) -> Unit,
    onHangUp: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val tall = Modifier.height(72.dp)
        if (call.phase == CallPhase.Ringing && canAnswer) AnswerButton(onAnswer, tall)
        if (call.phase == CallPhase.Active && (canAnswer || !call.muted)) {
            FilledTonalButton(onClick = { onMute(!call.muted) }, modifier = tall) {
                ButtonLabel(stringResource(if (call.muted) R.string.call_unmute else R.string.call_mute))
            }
        }
        if (call.phase == CallPhase.Active && call.other == null && (canAnswer || !call.held)) {
            FilledTonalButton(onClick = { onHold(!call.held) }, modifier = tall) {
                ButtonLabel(stringResource(if (call.held) R.string.call_resume else R.string.call_hold))
            }
        }
        Button(onClick = onHangUp, modifier = tall, colors = ButtonDefaults.buttonColors(containerColor = HangUpRed, contentColor = Color.White)) {
            ButtonLabel(stringResource(if (call.phase == CallPhase.Ringing) R.string.call_decline else R.string.call_hang_up))
        }
    }
}

/** The second call: who knocks or waits on hold, and what to do about them. */
@Composable
private fun SecondCall(
    name: String,
    knocking: Boolean,
    canAnswer: Boolean,
    canSwap: Boolean,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onSwap: () -> Unit,
) {
    HorizontalDivider()
    Text(
        stringResource(if (knocking) R.string.call_knocking else R.string.call_holding, name.ifBlank { stringResource(R.string.call_unknown) }),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val small = Modifier.height(64.dp)
        if (knocking) {
            if (canAnswer) AnswerButton(onAnswer, small)
            FilledTonalButton(onClick = onDecline, modifier = small) { ButtonLabel(stringResource(R.string.call_decline)) }
        } else if (canSwap && canAnswer) {
            Button(onClick = onSwap, modifier = small) { ButtonLabel(stringResource(R.string.call_swap)) }
        }
    }
}

/** Why a locked panel offers less, and the way to the pattern. */
@Composable
internal fun LockedNote(ringing: Boolean, onUnlock: (() -> Unit)?) {
    if (ringing) {
        Text(
            stringResource(R.string.call_locked),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    if (onUnlock != null) FilledTonalButton(onClick = onUnlock, modifier = Modifier.heightIn(min = 64.dp)) { ButtonLabel(stringResource(R.string.unlock)) }
}

@Composable
internal fun AnswerButton(onClick: () -> Unit, modifier: Modifier) {
    Button(onClick = onClick, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = AnswerGreen, contentColor = Color.White)) {
        ButtonLabel(stringResource(R.string.call_answer))
    }
}

/** The writing on one of the card's large buttons. */
@Composable
internal fun ButtonLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge)
}

/** A name on a button, which may be longer than the button: it is cut short. */
@Composable
internal fun NameLabel(name: String) {
    Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
