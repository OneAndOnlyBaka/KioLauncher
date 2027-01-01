// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.timer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KioTimerTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val day = KioTimer.MAX_DURATION

    private fun duration(text: String) = TimerJson.parseDuration(JsonPrimitive(text))
    private fun duration(number: Long) = TimerJson.parseDuration(JsonPrimitive(number))

    @Test
    fun `a timer runs for as long as it says`() {
        val timer = KioTimer.started("pasta", "Pasta", 9 * minute, now)
        assertEquals(9 * minute, timer.duration)
        assertEquals(9 * minute, timer.left(now))
        assertEquals(0, timer.left(now + 9 * minute))
    }

    @Test
    fun `a length outside the limits is brought within them, for the end as well`() {
        val none = KioTimer.started("a", "", 0, now)
        assertEquals(KioTimer.MIN_DURATION, none.duration)
        assertEquals(now + KioTimer.MIN_DURATION, none.endsAt)
        assertEquals(now + KioTimer.MIN_DURATION, KioTimer.started("a", "", -5 * minute, now).endsAt)
        val huge = KioTimer.started("a", "", Long.MAX_VALUE, now)
        assertEquals(day, huge.duration)
        assertEquals(now + day, huge.endsAt)
    }

    @Test
    fun `what is left is never less than nothing`() {
        val timer = KioTimer.started("a", "", minute, now)
        assertEquals(0, timer.left(now + 10 * minute))
        assertEquals(0, timer.copy(pausedLeft = -5).left(now))
    }

    @Test
    fun `a held timer keeps what was left and goes on from there`() {
        val timer = KioTimer.started("a", "", 10 * minute, now)
        val held = timer.pausedAt(now + 4 * minute)
        assertTrue(held.paused)
        assertEquals(6 * minute, held.left(now + 50 * minute))
        val again = held.resumedAt(now + 60 * minute)
        assertFalse(again.paused)
        assertEquals(now + 66 * minute, again.endsAt)
    }

    @Test
    fun `holding twice or going on twice changes nothing`() {
        val timer = KioTimer.started("a", "", 10 * minute, now)
        val held = timer.pausedAt(now + minute)
        assertEquals(held, held.pausedAt(now + 5 * minute))
        assertEquals(timer, timer.resumedAt(now + 5 * minute))
    }

    @Test
    fun `a timer that rings cannot be held`() {
        val ringing = KioTimer.started("a", "", minute, now).copy(ringing = true)
        assertEquals(ringing, ringing.pausedAt(now + 2 * minute))
    }

    @Test
    fun `a timer held after it ran out rings as soon as it goes on`() {
        val held = KioTimer.started("a", "", minute, now).pausedAt(now + 2 * minute)
        assertEquals(0L, held.pausedLeft)
        assertEquals(now + 3 * minute, held.resumedAt(now + 3 * minute).endsAt)
    }

    @Test
    fun `more time is added to the end, or to what a held timer has left`() {
        val timer = KioTimer.started("a", "", 10 * minute, now)
        assertEquals(now + 11 * minute, timer.extendedAt(minute, now + 3 * minute).endsAt)
        val held = timer.pausedAt(now + 4 * minute).extendedAt(minute, now + 5 * minute)
        assertEquals(7 * minute, held.pausedLeft)
    }

    @Test
    fun `a timer that rings starts again with just the added time`() {
        val ringing = KioTimer.started("a", "", minute, now).copy(ringing = true)
        val again = ringing.extendedAt(5 * minute, now + 2 * minute)
        assertFalse(again.ringing)
        assertEquals(now + 7 * minute, again.endsAt)
    }

    @Test
    fun `adding again and again does not get past a day`() {
        var running = KioTimer.started("a", "", day, now)
        var held = running.pausedAt(now)
        repeat(5) {
            running = running.extendedAt(day, now + minute)
            held = held.extendedAt(day, now + minute)
        }
        assertEquals(day, running.left(now + minute))
        assertEquals(day, held.left(now + minute))
        assertEquals(now + minute + day, KioTimer.started("a", "", minute, now).copy(ringing = true).extendedAt(Long.MAX_VALUE, now + minute).endsAt)
    }

    @Test
    fun `nothing is taken away by adding less than nothing`() {
        val timer = KioTimer.started("a", "", 10 * minute, now)
        assertEquals(timer, timer.extendedAt(-5 * minute, now))
    }

    @Test
    fun `ids are short and plain`() {
        assertTrue(KioTimer.isValidId("pasta_2"))
        assertTrue(KioTimer.isValidId("a".repeat(24)))
        for (bad in listOf("", "a".repeat(25), "Pasta", "pasta 2", "pasta/2", "nudeln-2", "töpfe", "a\n", "+", "#")) {
            assertFalse(bad, KioTimer.isValidId(bad))
        }
    }

    @Test
    fun `lengths are read as seconds or as a clock`() {
        assertEquals(1_000L, duration(1))
        assertEquals(1_000L, duration("1"))
        assertEquals(90_000L, duration(" 90 "))
        assertEquals(1_000L, duration("0:00:01"))
        assertEquals(1_000L, duration("00:01"))
        assertEquals(5_999_000L, duration("99:59"))
        assertEquals(3_723_000L, duration("1:02:03"))
        assertEquals(day, duration(86_400))
        assertEquals(day, duration("24:00:00"))
        assertEquals(day, duration("1440:00"))
        // More than sixty of a part is added up, not refused.
        assertEquals(5_400_000L, duration("0:90:00"))
    }

    @Test
    fun `lengths of nothing, below nothing or beyond a day are refused`() {
        assertNull(TimerJson.parseDuration(null))
        assertNull(duration(0))
        assertNull(duration("0"))
        assertNull(duration("00:00:00"))
        assertNull(duration(-60))
        assertNull(duration("-60"))
        assertNull(duration(86_401))
        assertNull(duration("24:00:01"))
        assertNull(duration("25:00:00"))
    }

    @Test
    fun `a part below nothing is not set off against the others`() {
        assertNull(duration("1:-30"))
        assertNull(duration("-1:90"))
        assertNull(duration("0:-0:30"))
        assertNull(duration("+1:30"))
    }

    @Test
    fun `a number too big to be multiplied does not come out as a short timer`() {
        // Times a thousand this is 1384 beyond what a Long holds.
        assertNull(duration(18_446_744_073_709_553))
        assertNull(duration("18446744073709553"))
        assertNull(duration(Long.MAX_VALUE))
        assertNull(duration(Long.MIN_VALUE))
        assertNull(duration("5124095576030432:00:00"))
        assertNull(duration("9".repeat(400)))
    }

    @Test
    fun `what is no length is refused`() {
        for (bad in listOf("", " ", ":", "1:", ":30", "1:2:3:4", "1.5", "1,5", "ten", "1 0", "1: 30", "0x10", "١٠", "1e2")) {
            assertNull(bad, duration(bad))
        }
        assertNull(TimerJson.parseDuration(JsonPrimitive(1.5)))
        assertNull(TimerJson.parseDuration(JsonPrimitive(true)))
    }

    @Test
    fun `a timer is set with a name that is cut and may be in any script`() {
        val long = TimerJson.parseSet("""{"duration":60,"name":"  ${"n".repeat(100)}  "}""")
        assertEquals("n".repeat(KioTimer.MAX_NAME), long?.name)
        assertEquals("Спагетти 🍝 面", TimerJson.parseSet("""{"duration":60,"name":"Спагетти 🍝 面"}""")?.name)
        assertEquals("", TimerJson.parseSet("""{"duration":60,"name":5}""")?.name)
        assertEquals("", TimerJson.parseSet("""{"duration":60,"name":null}""")?.name)
    }

    @Test
    fun `fields that are not known do not keep a timer from being set`() {
        assertEquals(TimerCommand.Set("tea", "", 180_000), TimerJson.parseSet("""{"id":"tea","duration":"3:00","colour":"green","nested":{"a":[1,2]}}"""))
    }

    @Test
    fun `a timer is not set by what is no message for it`() {
        val bad = listOf(
            "", " ", "60", "\"60\"", "[]", "[{\"duration\":60}]", "null", "{", "{}", """{"name":"Tea"}""",
            """{"duration":null}""", """{"duration":[60]}""", """{"duration":{"seconds":60}}""",
            """{"id":"Tea","duration":60}""", """{"id":"","duration":60}""", """{"id":"${"a".repeat(25)}","duration":60}""",
            """{"id":"../x","duration":60}""",
        )
        for (payload in bad) assertNull(payload, TimerJson.parseSet(payload))
    }

    @Test
    fun `a message of many fields is read all the same`() {
        val many = (1..5000).joinToString(",") { "\"k$it\":$it" }
        assertEquals(60_000L, TimerJson.parseSet("""{$many,"duration":60}""")?.duration)
    }

    @Test
    fun `commands need what they act on`() {
        assertEquals(TimerCommand.CancelAll, TimerJson.parseCommand("""{"command":"cancel_all"}"""))
        assertEquals(TimerCommand.CancelAll, TimerJson.parseCommand("""{"command":"cancel_all","id":"tea"}"""))
        assertEquals(TimerCommand.Add("tea", 60_000), TimerJson.parseCommand("""{"command":"add","id":"tea","duration":"1:00"}"""))
        val bad = listOf(
            "", "pause", "[]", "{}", """{"id":"tea"}""", """{"command":"pause"}""", """{"command":"pause","id":5}""",
            """{"command":5,"id":"tea"}""", """{"command":"PAUSE","id":"tea"}""", """{"command":"explode","id":"tea"}""",
            """{"command":"add","id":"tea"}""", """{"command":"add","id":"tea","duration":0}""",
            """{"command":"add","id":"tea","duration":-60}""", """{"command":"add","id":"tea","duration":"1:-30"}""",
        )
        for (payload in bad) assertNull(payload, TimerJson.parseCommand(payload))
    }

    @Test
    fun `stored timers come back with their state`() {
        val timers = listOf(
            KioTimer("a", "Tea \"green\" 茶", minute, now + minute),
            KioTimer("b", "", 5 * minute, now, pausedLeft = 1234),
            KioTimer("c", "", minute, now - minute, ringing = true),
        )
        assertEquals(timers, TimerJson.decodeStore(TimerJson.encodeStore(timers)))
        assertEquals(emptyList<KioTimer>(), TimerJson.decodeStore(TimerJson.encodeStore(emptyList())))
    }

    @Test
    fun `a file that is damaged gives the timers that can still be read`() {
        for (broken in listOf("", "{}", "null", "[", "\"x\"", "5")) assertEquals(broken, emptyList<KioTimer>(), TimerJson.decodeStore(broken))
        val mixed = """[5, null, "x", [], {"id":"no_duration","ends_at":5}, {"id":"no_end","duration":5},
            {"duration":5,"ends_at":5}, {"id":7,"duration":5,"ends_at":5}, {"id":"text","duration":"x","ends_at":5},
            {"id":"good","duration":60000,"ends_at":99,"paused_left":"x","ringing":"perhaps","name":5}]"""
        assertEquals(listOf(KioTimer("good", "", 60_000, 99)), TimerJson.decodeStore(mixed))
    }

    @Test
    fun `Home Assistant is told the timers, the one that ends first before the others`() {
        val timers = listOf(
            KioTimer("slow", "Roast", 90 * minute, now + 90 * minute),
            KioTimer("held", "Tea", 5 * minute, now, pausedLeft = 2 * minute),
            KioTimer("rings", "", minute, now - 1000, ringing = true),
        )
        val list = Json.parseToJsonElement(TimerJson.attributes(timers, now)).jsonObject["timers"] as JsonArray
        assertEquals(listOf("rings", "held", "slow"), list.map { (it.jsonObject["id"] as JsonPrimitive).content })
        fun field(index: Int, key: String) = (list[index].jsonObject[key] as? JsonPrimitive)?.content
        assertEquals("0:00", field(0, "remaining"))
        assertEquals("true", field(0, "ringing"))
        assertEquals("2:00", field(1, "remaining"))
        assertEquals("true", field(1, "paused"))
        assertNull(field(1, "ends_at"))
        assertEquals("1:30:00", field(2, "remaining"))
        assertEquals("2027-01-15T09:30:00Z", field(2, "ends_at"))
        assertEquals("""{"timers":[]}""", TimerJson.attributes(emptyList(), now))
    }

    @Test
    fun `an event names the timer, whatever is in its name`() {
        val event = Json.parseToJsonElement(TimerJson.event("finished", KioTimer("a", "Say \"when\"\n", minute, now), now - 1_500)) as JsonObject
        assertEquals(mapOf("event_type" to "finished", "id" to "a", "name" to "Say \"when\"\n", "left" to "1500"), event.mapValues { (it.value as JsonPrimitive).content })
    }

    @Test
    fun `the time left is shown with a begun second counted in full`() {
        assertEquals("0:00", TimerJson.clock(0))
        assertEquals("0:01", TimerJson.clock(1))
        assertEquals("0:01", TimerJson.clock(1000))
        assertEquals("0:02", TimerJson.clock(1001))
        assertEquals("1:00", TimerJson.clock(59_001))
        assertEquals("59:59", TimerJson.clock(3_599_000))
        assertEquals("1:00:00", TimerJson.clock(3_599_001))
        assertEquals("24:00:00", TimerJson.clock(day))
        assertEquals("100:00:00", TimerJson.clock(360_000_000))
    }
}
