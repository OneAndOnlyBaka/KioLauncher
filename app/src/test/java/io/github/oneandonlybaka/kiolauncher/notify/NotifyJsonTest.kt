// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.board.Gauge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

    private fun shown(payload: String) = (NotifyJson.parse(payload) as? NotifyCommand.Show)?.message

    @Test
    fun `texts, ids and labels are cut to what the panel can show`() {
        val long = "x".repeat(10_000)
        val message = shown("""{"id":"$long","title":"$long","message":"$long","actions":[{"id":"$long","label":"$long"}]}""")!!
        assertEquals(64, message.id.length)
        assertEquals(500, message.title.length)
        assertEquals(500, message.message.length)
        assertEquals(NotifyAction("x".repeat(64), "x".repeat(40)), message.actions.single())
        assertEquals(500, shown(long)?.message?.length)
    }

    @Test
    fun `texts may be in any script and are trimmed`() {
        val message = shown("""{"id":" tür ","title":"  Haustür 🚪 ","message":"\n呼び鈴 \"dring\"\t","actions":[{"id":" öffnen ","label":" Öffnen "}]}""")
        assertEquals(NotifyMessage("tür", "Haustür 🚪", "呼び鈴 \"dring\"", listOf(NotifyAction("öffnen", "Öffnen")), 0, false), message)
        assertEquals("Привет", shown("  Привет \n")?.message)
    }

    @Test
    fun `fields of the wrong kind count as missing, and unknown ones are passed over`() {
        assertEquals(NotifyMessage("default", "", "x", emptyList(), 0, false), shown("""{"id":5,"title":7,"message":"x","wake":"perhaps","colour":"red","nested":{"a":[1]}}"""))
        assertEquals(NotifyMessage("default", "", "x", emptyList(), 0, false), shown("""{"id":"  ","message":"x","wake":null}"""))
        assertEquals(NotifyCommand.Remove("door"), NotifyJson.parse("""{"id":"door","title":7,"message":["x"]}"""))
        assertEquals(NotifyCommand.Remove("default"), NotifyJson.parse(" \n\t "))
        assertEquals(NotifyCommand.Remove("default"), NotifyJson.parse("{}"))
        assertEquals(NotifyCommand.Remove("default"), NotifyJson.parse("""{"title":" ","message":"\n"}"""))
    }

    @Test
    fun `a message has at most four buttons and a timeout of at most a day`() {
        assertEquals(4, shown("""{"message":"x","actions":[{"id":"1"},{"id":"2"},{"id":"3"},{"id":"4"}]}""")?.actions?.size)
        assertEquals(emptyList<NotifyAction>(), shown("""{"message":"x","actions":[]}""")?.actions)
        assertEquals(0, shown("""{"message":"x","timeout":0}""")?.timeoutSeconds)
        assertEquals(NotifyJson.MAX_TIMEOUT_SECONDS, shown("""{"message":"x","timeout":86400}""")?.timeoutSeconds)
        assertEquals(60, shown("""{"message":"x","timeout":"60"}""")?.timeoutSeconds)
        // As a template gives it when it has no number: no timeout, like a field that is not there.
        assertEquals(0, shown("""{"message":"x","timeout":null}""")?.timeoutSeconds)
        assertEquals(NotifyMessage("door", "", "x", emptyList(), 0, true), shown("""{"id":"door","message":"x","timeout":null,"wake":true}"""))
        val bad = listOf(
            """"timeout":86401""", """"timeout":"null"""", """"timeout":""""", """"timeout":-1""", """"timeout":1.5""", """"timeout":99999999999999999999""", """"timeout":true""", """"timeout":[60]""",
            """"actions":{"id":"open"}""", """"actions":null""", """"actions":["open"]""", """"actions":[{"id":""}]""", """"actions":[{"id":"  "}]""",
            """"actions":[{"id":5}]""", """"actions":[{"id":"a"},null]""",
        )
        for (field in bad) assertNull(field, NotifyJson.parse("""{"message":"x",$field}"""))
    }

    @Test
    fun `what begins like JSON and is none is not shown as text`() {
        for (payload in listOf("{", "{message: x}", "{\"message\":\"x\"} trailing", "{\"message\":\"x\"")) assertNull(payload, NotifyJson.parse(payload))
        // Anything else is a sentence, also what looks like a list.
        assertEquals("[1,2]", shown("[1,2]")?.message)
        assertEquals("null", shown("null")?.message)
    }

    @Test
    fun `an answer is valid JSON whatever is in the ids`() {
        val answer = Json.parseToJsonElement(NotifyJson.response("action", "do\"or\n", "öp\\en")) as JsonObject
        assertEquals(mapOf("event_type" to "action", "id" to "do\"or\n", "action" to "öp\\en"), answer.mapValues { (it.value as JsonPrimitive).content })
    }

    @Test
    fun `a stored message has no more time left than its timeout`() {
        val message = NotifyMessage("a", "", "x", emptyList(), 60, false)
        assertEquals(60_000, StoredMessage(message, 1_060_000).left(1_000_000))
        assertEquals(1, StoredMessage(message, 1_060_000).left(1_059_999))
        assertEquals(0, StoredMessage(message, 1_060_000).left(1_060_000))
        assertEquals(0, StoredMessage(message, 1_060_000).left(9_000_000))
        assertEquals(60_000, StoredMessage(message, 1_060_000).left(0))
        assertEquals(60_000, StoredMessage(message, Long.MAX_VALUE).left(-5))
    }

    @Test
    fun `stored entries that are damaged are left out and bad ends count as none`() {
        val text = """[{"id":"a","message":"x","expires_at":-5}, {"id":"b","message":"x","expires_at":"soon"}, {"id":"c","message":"x","timeout":-1},
            {"id":"d","message":"x","actions":[{"label":"no id"}]}, [], "x", {"id":"e","title":"T","expires_at":12}]"""
        assertEquals(listOf("a" to 0L, "b" to 0L, "e" to 12L), NotifyJson.restore(text).map { it.message.id to it.expiresAt })
    }

    @Test
    fun `a message shows a bar, a spinner or a countdown`() {
        fun gauge(fields: String) = shown("""{"message":"x",$fields}""")!!.gauge
        assertEquals(Gauge.Percent(68), gauge(""""progress":68"""))
        assertEquals(Gauge.Percent(68), gauge(""""progress":"67.6""""))
        assertEquals(Gauge.Spinner, gauge(""""progress":"spinner""""))
        assertEquals(Gauge.Countdown(90_000), gauge(""""countdown":90"""))
        assertEquals(Gauge.Countdown(90_000), gauge(""""countdown":"00:01:30","progress":null"""))
        // As a template gives it when it has no number.
        assertNull(gauge(""""progress":null"""))
        val bad = listOf(""""progress":101""", """"progress":-1""", """"progress":"soon"""", """"progress":"NaN"""", """"progress":[5]""", """"progress":true""",
            """"countdown":0""", """"countdown":"soon"""", """"countdown":{}""", """"countdown":90000""", """"progress":5,"countdown":60""")
        for (field in bad) assertNull(field, NotifyJson.parse("""{"message":"x",$field}"""))
    }

    @Test
    fun `a gauge alone is no message, but can be changed alone`() {
        assertEquals(NotifyCommand.Remove("wash"), NotifyJson.parse("""{"id":"wash","message":"","progress":50}"""))
        assertEquals(NotifyCommand.Update("wash", null, false, Gauge.Percent(50)), NotifyJson.parse("""{"id":"wash","update":true,"progress":50}"""))
        assertEquals(NotifyCommand.Update("wash", emptyList(), false, Gauge.Spinner), NotifyJson.parse("""{"id":"wash","update":true,"progress":"spinner","media":[]}"""))
        assertNull(NotifyJson.parse("""{"id":"wash","update":true}"""))
        assertNull(NotifyJson.parse("""{"id":"wash","update":true,"progress":null}"""))
        assertNull(NotifyJson.parse("""{"id":"wash","update":true,"progress":200,"media":[]}"""))
    }

    @Test
    fun `gauges come back as they were stored, a countdown with its beginning`() {
        val stored = listOf(Gauge.Percent(5) to 0L, Gauge.Spinner to 0L, Gauge.Countdown(90_000) to 1_800_000_000_000)
            .map { (gauge, since) -> StoredMessage(NotifyMessage("a", "", "x", emptyList(), 0, false, gauge = gauge, since = since), 0) }
        assertEquals(stored, NotifyJson.restore(NotifyJson.store(stored)))
    }
}
