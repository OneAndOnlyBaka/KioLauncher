// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClockItemJsonTest {
    private fun item(json: String) = (ClockItemJson.parse(json) as? ClockItemCommand.Show)?.item

    @Test
    fun `everything that can be said`() {
        assertEquals(
            ClockItem("washer", "Washing machine", "household", Tone.Info, "mdi:washing-machine", Gauge.Percent(68), 600),
            item("""{"id":"washer","text":" Washing\n machine ","category":"household","tone":"info","icon":"mdi:washing-machine","progress":68,"timeout":600}"""),
        )
        assertEquals(ClockItem("a", "A"), item("""{"id":"a","text":"A"}"""))
        assertEquals("null is as good as nothing", ClockItem("a", "A"), item("""{"id":"a","text":"A","category":null,"tone":null,"icon":null,"progress":null,"countdown":null,"timeout":null}"""))
        assertEquals("an entity without an icon", ClockItem("a", "A"), item("""{"id":"a","text":"A","icon":""}"""))
        assertEquals("the id of an entity", "binary_sensor.bathroom_window", item("""{"id":"binary_sensor.bathroom_window","text":"A"}""")?.id)
    }

    @Test
    fun `gauges as templates write them`() {
        for ((written, value) in listOf("0" to 0, "100" to 100, "67.6" to 68, "\"42\"" to 42, "\"42.4\"" to 42)) {
            assertEquals(written, Gauge.Percent(value), item("""{"id":"a","text":"A","progress":$written}""")?.gauge)
        }
        assertEquals(Gauge.Spinner, item("""{"id":"a","text":"A","progress":"spinner"}""")?.gauge)
        for ((written, seconds) in listOf("\"00:25:00\"" to 1500L, "\"1:30\"" to 90L, "45" to 45L)) {
            assertEquals(written, Gauge.Countdown(seconds * 1000), item("""{"id":"a","text":"A","countdown":$written}""")?.gauge)
        }
    }

    @Test
    fun `taking an item away`() {
        assertEquals(ClockItemCommand.Remove("a"), ClockItemJson.parse("""{"id":"a"}"""))
        assertEquals(ClockItemCommand.Remove("a"), ClockItemJson.parse("""{"id":"a","text":" ","tone":"alarm"}"""))
        assertNull("a text that was forgotten takes nothing away", ClockItemJson.parse("""{"id":"a","progress":70}"""))
    }

    @Test
    fun `refused as a whole`() {
        for (part in listOf(
            "\"tone\":\"red\"", "\"tone\":\"#ff0000\"", "\"tone\":1", "\"category\":\"two words\"", "\"category\":5", "\"icon\":7", "\"icon\":\"${"x".repeat(101)}\"",
            "\"progress\":101", "\"progress\":-1", "\"progress\":\"NaN\"", "\"progress\":\"unknown\"", "\"progress\":true", "\"progress\":[1]",
            "\"countdown\":0", "\"countdown\":\"25:00:00\"", "\"countdown\":\"soon\"", "\"progress\":5,\"countdown\":60",
            "\"timeout\":0", "\"timeout\":604801", "\"timeout\":\"x\"",
        )) assertNull(part, ClockItemJson.parse("""{"id":"a","text":"A",$part}"""))
        for (payload in listOf("", "Text", "[]", "{", "{}", """{"text":"A"}""", """{"id":"","text":"A"}""", """{"id":"a b","text":"A"}""", """{"id":"${"x".repeat(65)}","text":"A"}""", """{"id":"a","text":5}""")) {
            assertNull(payload, ClockItemJson.parse(payload))
        }
    }

    @Test
    fun `a long text is cut, never through a sign of two parts`() {
        assertEquals("x".repeat(60), item("""{"id":"a","text":"${"x".repeat(60)}"}""")?.text)
        assertEquals("x".repeat(59) + "…", item("""{"id":"a","text":"${"x".repeat(61)}"}""")?.text)
        val words = "Kellerfenster Wohnzimmerfenster Badezimmerfenster und Terrassentür offen"
        assertEquals("Kellerfenster Wohnzimmerfenster Badezimmerfenster und…", item("""{"id":"a","text":"$words"}""")?.text)
        assertEquals("x".repeat(58) + "…", item("""{"id":"a","text":"${"x".repeat(58)}😀😀"}""")?.text)
    }

    @Test
    fun `kept over a restart`() {
        val all = listOf(
            PlacedItem(ClockItem("a", "A \"quoted\"", "c", Tone.Alarm, "mdi:door", Gauge.Percent(3), 60), 5),
            PlacedItem(ClockItem("b", "B", gauge = Gauge.Spinner), 6),
            PlacedItem(ClockItem("c", "C", gauge = Gauge.Countdown(90_000)), 7),
        )
        assertEquals(all, ClockItemJson.restore(ClockItemJson.store(all)))
        assertEquals(listOf(all[1]), ClockItemJson.restore("""[{"id":"x"},5,{"id":"b","text":"B","progress":"spinner","since":6},{"id":"y","text":"Y"}]"""))
        assertEquals(emptyList<PlacedItem>(), ClockItemJson.restore("rubbish"))
    }

    @Test
    fun `how long an item stays`() {
        assertEquals(24 * 3600_000L, ClockItem("a", "A").lifetime)
        assertEquals("a minute at zero", 150_000L, ClockItem("a", "A", gauge = Gauge.Countdown(90_000)).lifetime)
        assertEquals(30_000L, ClockItem("a", "A", gauge = Gauge.Countdown(90_000), timeoutSeconds = 30).lifetime)
        assertEquals("a clock that is behind does not make it longer", 30_000L, PlacedItem(ClockItem("a", "A", timeoutSeconds = 30), since = 1_000_000).left(now = 5))
    }

    @Test
    fun `a key nobody knows is a typing error`() {
        assertNull(ClockItemJson.parse("""{"id":"leak","text":"Water","tonne":"alarm"}"""))
        assertNull(ClockItemJson.parse("""{"id":"leak","text":"Water","since":5}"""))
    }

    @Test
    fun `signs that disturb the lines beside it are left out`() {
        fun text(raw: String) = (ClockItemJson.parse("""{"id":"a","text":"$raw"}""") as ClockItemCommand.Show).item.text
        assertEquals("a b", text("a\u202Eb"))
        assertEquals("one two", text("one\\n\\u0007two"))
        assertEquals("a" + "\u0301".repeat(4) + "b", text("a" + "\u0301".repeat(30) + "b"))
    }
}
