// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.data.Config
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DoorStationTest {
    private val street = DoorStation(1, "Street", "20", buttons = listOf("Open=#1", "Light=#3"))
    private val garden = DoorStation(3, "Garden", "21", call = "31", buttons = listOf("Open=#7", "Gate=#8"), camera = "rtsp://cam.example/x", cameraUser = "cam")
    private val both = listOf(street, garden)

    private fun call(number: String) = PhoneCall(CallPhase.Active, number, number)

    @Test
    fun aDoorIsKnownByEitherOfItsNumbers() {
        assertEquals(street, DoorStation.of(call("20"), both))
        assertEquals(garden, DoorStation.of(call("21"), both))
        assertEquals(garden, DoorStation.of(call("31"), both))
        assertNull(DoorStation.of(call("40"), both))
        assertNull(DoorStation.of(call(""), listOf(garden.copy(number = "", call = ""))))
    }

    @Test
    fun onlyTheFirstDoorMayBeAnybodyAndOnlyWithoutANumber() {
        val open = street.copy(number = "")
        assertEquals(open, DoorStation.of(call("40"), listOf(open, garden)))
        assertEquals(garden, DoorStation.of(call("21"), listOf(open, garden)))
        assertNull(DoorStation.of(call("40"), listOf(open.copy(call = "20"), garden)))
        assertNull(DoorStation.of(call("40"), listOf(garden.copy(number = "", call = ""))))
    }

    @Test
    fun withoutACallAButtonCallsItsDoor() {
        fun press(door: String?, button: String?) = DoorStation.press(both, null, door, button)
        assertEquals(DoorStation.Press("#1", "20", null), press(null, null))
        assertEquals(DoorStation.Press("#1", "20", null), press(null, "open"))
        assertEquals(DoorStation.Press("#8", "31", null), press(null, "Gate"))
        assertEquals(DoorStation.Press("#7", "31", null), press("garden", "Open"))
        assertEquals(DoorStation.Press("#7", "31", null), press("Garden", null))
        assertNull(press("Garden", "Light"))
        assertNull(press("Cellar", null))
    }

    @Test
    fun duringACallOnlyTheDoorOnTheLineGetsKeys() {
        assertEquals("#7", DoorStation.press(both, call("21"), null, "Open")?.keys)
        assertEquals("#1", DoorStation.press(both, call("20"), null, "Open")?.keys)
        // The telephone app compares it with who is on the line when the keys arrive there.
        assertEquals("21", DoorStation.press(both, call("21"), null, "Open")?.during)
        // The garden's code would open something else at the street door.
        assertNull(DoorStation.press(both, call("20"), "Garden", "Open"))
        assertNull(DoorStation.press(both, call("20"), null, "Gate"))
        assertNull(DoorStation.press(both, call("40"), null, "Open"))
        // Neither does somebody else learn the code of the only door, unless it has no number to be known by.
        assertNull(DoorStation.press(listOf(street), call("40"), null, null))
        assertEquals("#1", DoorStation.press(listOf(street.copy(number = "", call = "")), call("40"), null, null)?.keys)
    }

    @Test
    fun whatIsStoredComesBack() {
        val more = listOf(garden, DoorStation(5, number = "25"))
        assertEquals(more, DoorStation.more(DoorStation.json(more, cameras = true)))
        val told = DoorStation.json(more, cameras = false).toString()
        assertFalse(told, "cam" in told)
    }

    @Test
    fun whatCannotBeUsedIsRefused() {
        fun more(text: String) = DoorStation.more(Json.parseToJsonElement(text))
        for (bad in listOf(
            "{}", "[1]", "[{}]", "[{\"slot\":1}]", "[{\"slot\":7}]", "[{\"slot\":\"2\"}]", "[{\"slot\":2,\"name\":3}]",
            "[{\"slot\":2,\"number\":\"2 1\"}]", "[{\"slot\":2,\"call\":\"${"1".repeat(65)}\"}]", "[{\"slot\":2,\"name\":\"${"n".repeat(41)}\"}]",
            "[{\"slot\":2,\"buttons\":[\"Open\"]}]", "[{\"slot\":2,\"buttons\":\"Open=#1\"}]", "[{\"slot\":2,\"camera\":\"rtsp://u:p@cam.example/\"}]",
            "[{\"slot\":2,\"number\":\"1\"},{\"slot\":2,\"number\":\"2\"}]",
        )) assertNull(bad, more(bad))
        assertNull(DoorStation.more(null))
        assertEquals(emptyList<DoorStation>(), more("[{\"slot\":2}]"))
    }

    @Test
    fun aDoorIsPutInItsPlaceOrTakenAway() {
        val config = Config().withDoor(garden).withDoor(street)
        assertEquals("20", config.sipDoorNumber)
        assertEquals(both, config.doors)
        assertEquals(listOf(street), config.withDoor(DoorStation(3)).doors)
        assertEquals(DoorStation(2), config.door(2))
    }
}
