// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * An intercom at a door, reached over the telephone system.
 *
 * @param slot its place, from 1 to [MAX]. It stays when another one is removed, as the password of the camera is kept under it.
 * @param number what the intercom calls from, and is called at unless [call] says otherwise.
 * @param call where to call it, if that differs from the number it shows.
 * @param buttons one `Name=Keys` each, see [DoorButton].
 * @param camera asked by the tablet itself, see `media/DoorCamera.kt`; never told over MQTT.
 */
data class DoorStation(
    val slot: Int,
    val name: String = "",
    val number: String = "",
    val call: String = "",
    val buttons: List<String> = emptyList(),
    val camera: String = "",
    val cameraUser: String = "",
) {
    val isEmpty: Boolean
        get() = name.isEmpty() && number.isEmpty() && call.isEmpty() && buttons.isEmpty() && camera.isEmpty() && cameraUser.isEmpty()

    /** The number that reaches it; empty if it cannot be called. */
    val dial: String get() = call.ifEmpty { number }

    val doorButtons: List<DoorButton> get() = DoorButton.parse(buttons)

    private fun has(other: String) = other.isNotEmpty() && (other == number || other == call)

    /**
     * What a button sends, and the number to call for it if there is no call.
     * @param during the number of the call the keys are meant for; null if there was none.
     */
    data class Press(val keys: String, val number: String, val during: String?)

    companion object {
        const val MAX = 6

        /** The places beside the first door, which has settings of its own. */
        val MORE = 2..MAX
        const val MAX_NAME = 40
        const val MAX_NUMBER = 64
        const val MAX_BUTTONS = 50

        fun nameValid(text: String) = text.length <= MAX_NAME && text.none(Char::isISOControl)

        fun numberValid(text: String) = text.length <= MAX_NUMBER && text.none(Char::isWhitespace)

        fun buttonsValid(lines: List<String>) = lines.size <= MAX_BUTTONS && DoorButton.parse(lines).size == lines.size

        /**
         * The door [call] comes from or goes to, or null if it is somebody else. The first door may be without a number:
         * then every call that belongs to no other door may be that one.
         */
        fun of(call: PhoneCall, doors: List<DoorStation>): DoorStation? =
            doors.firstOrNull { it.has(call.number) } ?: doors.firstOrNull { it.slot == 1 && it.number.isEmpty() && it.call.isEmpty() }

        /**
         * The button Home Assistant asks for: called [button], or the first there is, at the door called [door] or at any.
         * The door that is spoken with goes first. While somebody is on the line only their own door can be opened:
         * the keys go into that call, and at another door they may mean something else.
         * and to somebody else they would give the code away.
         */
        fun press(doors: List<DoorStation>, call: PhoneCall?, door: String?, button: String?): Press? {
            val speaking = call?.let { of(it, doors) }
            val station = (listOfNotNull(speaking) + doors)
                .filter { door == null || it.name.equals(door, ignoreCase = true) }
                .firstOrNull { it.find(button) != null } ?: return null
            if (call != null && station != speaking) return null
            return station.find(button)?.let { Press(it.keys, station.dial, call?.number) }
        }

        private fun DoorStation.find(button: String?) =
            if (button == null) doorButtons.firstOrNull() else doorButtons.firstOrNull { it.name.equals(button, ignoreCase = true) }

        /** The [doors] as they are stored; without [cameras] as Home Assistant may read them. */
        fun json(doors: List<DoorStation>, cameras: Boolean): JsonArray = buildJsonArray {
            for (door in doors) add(
                buildJsonObject {
                    put("slot", door.slot)
                    put("name", door.name)
                    put("number", door.number)
                    put("call", door.call)
                    putJsonArray("buttons") { door.buttons.forEach { add(JsonPrimitive(it)) } }
                    if (cameras) {
                        put("camera", door.camera)
                        put("camera_user", door.cameraUser)
                    }
                },
            )
        }

        /** The doors beside the first one out of what [json] made; null if anything in it cannot be used. */
        fun more(value: JsonElement?): List<DoorStation>? {
            val doors = (value as? JsonArray ?: return null).map { one(it as? JsonObject ?: return null) ?: return null }
            return doors.takeIf { list -> list.map { it.slot }.distinct().size == list.size }?.filterNot { it.isEmpty }?.sortedBy { it.slot }
        }

        private fun one(fields: JsonObject): DoorStation? {
            fun text(key: String): String? = if (key in fields) fields[key].textOrNull()?.trim() else ""
            return DoorStation(
                slot = (fields["slot"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in MORE } ?: return null,
                name = text("name")?.takeIf(::nameValid) ?: return null,
                number = text("number")?.takeIf(::numberValid) ?: return null,
                call = text("call")?.takeIf(::numberValid) ?: return null,
                buttons = (fields["buttons"] ?: JsonArray(emptyList())).let { it as? JsonArray }
                    ?.map { it.textOrNull()?.trim() ?: return null }?.takeIf(::buttonsValid) ?: return null,
                camera = text("camera")?.takeIf(DoorCameraAddress::isValid) ?: return null,
                cameraUser = text("camera_user")?.takeIf { it.length <= DoorCameraAddress.MAX_NAME } ?: return null,
            )
        }
    }
}
