// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.media.DoorCamera
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCall

/** What is seen beside [call]: the camera at the door if it is the door, then what Home Assistant meant for a call. */
@Composable
fun callTiles(app: KioApp, config: Config?, call: PhoneCall?, messages: List<NotifyMessage>): List<Tile> {
    if (call == null || config == null) return emptyList()
    val label = stringResource(R.string.call_door_station)
    // Also where the door knocks or waits behind this call.
    val atDoors = listOfNotNull(call, call.other).mapNotNull { DoorStation.of(it, config.doors) }.distinct().filter { it.camera.isNotEmpty() }
    val door = atDoors.map { station ->
        key(station.slot) {
            val password by app.secrets.doorCameraPassword(station.slot).collectAsStateWithLifecycle()
            remember(station, password, label) { DoorCamera(station.camera, station.cameraUser, password).tile(station.name.ifEmpty { label }) }
        }
    }
    val media = Gallery.inOrder(Gallery.atCall(messages))
    return door + remember(media) { media.map(app.media::tile) }
}

/** The card of [call] with everything on it wired to the telephone. */
@Composable
fun WiredCallCard(app: KioApp, config: Config?, call: PhoneCall?, canAnswer: Boolean, canCall: Boolean, onUnlock: (() -> Unit)? = null) {
    val canTransfer by app.phone.canTransfer.collectAsStateWithLifecycle()
    val targets = config?.sipTargets.orEmpty()
    CallCard(
        call = call,
        canAnswer = canAnswer,
        canCall = canCall,
        doors = remember(config) { config?.doors.orEmpty() },
        targets = remember(targets) { CallTarget.parse(targets) },
        onAnswer = app.phone::answer,
        onHangUp = app.phone::hangUp,
        onDecline = app.phone::decline,
        onHold = app.phone::hold,
        onSwap = app.phone::swap,
        onDial = app.phone::dial,
        onTransfer = (app.phone::transfer).takeIf { canTransfer },
        onConnect = (app.phone::connectBoth).takeIf { canTransfer },
        onDoor = { door, button -> app.phone.door(DoorStation.Press(button.keys, door.dial, call?.number)) },
        onMute = app.phone::setMuted,
        onUnlock = onUnlock,
    )
}
