// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotifyJsonTest {
    @Test
    fun fullMessage() {
        val parsed = NotifyJson.parse(
            """{"id":"door","title":"Front door","message":"The doorbell rang",
               "actions":[{"id":"open","label":"Open"},{"id":"ignore"}],"timeout":60,"wake":true}""",
        )
        assertEquals(
            NotifyCommand.Show(
                NotifyMessage(
                    "door", "Front door", "The doorbell rang",
                    listOf(NotifyAction("open", "Open"), NotifyAction("ignore", "ignore")), 60, true,
                ),
            ),
            parsed,
        )
    }

    @Test
    fun defaultsAndPlainText() {
        assertEquals(
            NotifyCommand.Show(NotifyMessage("default", "", "Hallo", emptyList(), 0, false)),
            NotifyJson.parse("""{"message":"Hallo"}"""),
        )
        assertEquals(
            NotifyCommand.Show(NotifyMessage("default", "", "Washing machine done", emptyList(), 0, false)),
            NotifyJson.parse("Washing machine done"),
        )
    }

    @Test
    fun emptyTextRemoves() {
        assertEquals(NotifyCommand.Remove("door"), NotifyJson.parse("""{"id":"door","message":""}"""))
        assertEquals(NotifyCommand.Remove("default"), NotifyJson.parse(""))
    }

    @Test
    fun rejectsBrokenInput() {
        assertNull(NotifyJson.parse("""{"message":"x","actions":"open"}"""))
        assertNull(NotifyJson.parse("""{"message":"x","actions":[{"label":"no id"}]}"""))
        assertNull(NotifyJson.parse("""{"message":"x","timeout":-5}"""))
        assertNull(NotifyJson.parse("""{"message":"x","timeout":"soon"}"""))
        assertNull(NotifyJson.parse("""{"message":"x","actions":[{"id":"1"},{"id":"2"},{"id":"3"},{"id":"4"},{"id":"5"}]}"""))
        assertNull(NotifyJson.parse("""{"message":"""))
    }

    @Test
    fun responsePayload() {
        assertEquals("""{"event_type":"action","id":"door","action":"open"}""", NotifyJson.response("action", "door", "open"))
        assertEquals("""{"event_type":"timeout","id":"door"}""", NotifyJson.response("timeout", "door", null))
    }

    @Test
    fun waitingMessagesComeBackAsTheyWereStored() {
        val door = NotifyMessage("door", "Front door", "The \"doorbell\" rang", listOf(NotifyAction("open", "Open"), NotifyAction("no", "No")), 60, true)
        val note = NotifyMessage("note", "", "Take out the bins", emptyList(), 0, false)
        val stored = listOf(StoredMessage(door, 1_800_000_000_000), StoredMessage(note, 0))
        assertEquals(stored, NotifyJson.restore(NotifyJson.store(stored)))
    }

    @Test
    fun aBrokenStoreGivesNoMessages() {
        assertEquals(emptyList<StoredMessage>(), NotifyJson.restore("not json"))
        assertEquals(emptyList<StoredMessage>(), NotifyJson.restore("{}"))
        assertEquals(1, NotifyJson.restore("[{\"id\":\"a\",\"message\":\"x\"},{\"id\":\"b\"},7]").size)
    }
}
