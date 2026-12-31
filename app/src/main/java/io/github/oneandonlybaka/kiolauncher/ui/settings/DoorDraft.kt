// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import java.io.Serializable

/** A door intercom as it stands in the form, with one button on each line of [buttons]. Serializable to outlast a rotation. */
internal data class DoorDraft(
    val slot: Int,
    val name: String = "",
    val number: String = "",
    val call: String = "",
    val buttons: String = "",
    val camera: String = "",
    val cameraUser: String = "",
) : Serializable {
    constructor(door: DoorStation) : this(door.slot, door.name, door.number, door.call, door.buttons.joinToString("\n"), door.camera, door.cameraUser)

    val buttonsValid: Boolean get() = DoorStation.buttonsValid(filledLines(buttons))
    val cameraValid: Boolean get() = DoorCameraAddress.isValid(camera.trim())

    /** What is to be saved; a field that is not valid at the moment keeps what is [stored]. */
    fun station(stored: DoorStation) = DoorStation(
        slot = slot,
        name = name.trim().take(DoorStation.MAX_NAME),
        number = number.trim().take(DoorStation.MAX_NUMBER),
        call = call.trim().take(DoorStation.MAX_NUMBER),
        buttons = if (buttonsValid) filledLines(buttons) else stored.buttons,
        camera = if (cameraValid) camera.trim() else stored.camera,
        cameraUser = cameraUser.trim().take(DoorCameraAddress.MAX_NAME),
    )

    companion object {
        private const val serialVersionUID = 1L

        /** The doors of the form: the first one always, the others as far as they are set up. */
        fun all(doors: List<DoorStation>): List<DoorDraft> =
            listOf(DoorDraft(doors.firstOrNull { it.slot == 1 } ?: DoorStation(1))) + doors.filter { it.slot != 1 }.map(::DoorDraft)
    }
}
