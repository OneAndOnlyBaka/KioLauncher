// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMarks
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.alarm.SoundWords
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the broker keeps of the tablet, as Home Assistant would find it. */
@OptIn(ExperimentalCoroutinesApi::class)
class HaEntitiesTest {
    private val scope = TestScope()
    private val t = Topics("test1")
    private val device = DeviceInfo("test1", "Hall", "Maker", "Model", "1.0")
    private val config = Config(deviceId = "test1", signedOnly = false, motionEnabled = true)

    /** Every message in order; an empty one takes back what was kept. */
    private val sent = mutableListOf<Pair<String, String>>()
    private val kept get() = sent.toMap().filterValues { it.isNotEmpty() }
    private var connected = true
    private var player = false
    private var key = ""

    /** How far the tablet's clock is ahead. */
    private var ahead = 0L
    private val alarms = MutableStateFlow<List<Alarm>>(emptyList())
    private val sounds = MutableStateFlow(AlarmSounds(emptyList(), emptyList(), SoundWords("Default", "File", "Radio", "Playlist")))
    private val names = object : Names {
        override fun of(key: String): String? = null
        override fun alarm(name: String) = "Wecker $name"
        override fun alarmSound(name: String) = "Klang $name"
    }

    private var marks = AlarmMarks()
    private val entities = HaEntities(
        { topic, payload, retain ->
            assertTrue("$topic has to outlast a restart of Home Assistant", retain)
            sent += topic to payload
        },
        { connected }, alarms, { alarms.value to marks }, sounds, names, { Equipment(SensorCaps(light = true, motion = true), player) }, { key }, scope,
        clock = { EPOCH + ahead + scope.currentTime }, uptime = { scope.currentTime },
    )

    private fun start(config: Config = this.config) {
        entities.configure(config)
        entities.moveTo(t, device)
        entities.announce()
    }

    private fun publishAlarms(vararg list: Alarm) {
        alarms.value = list.toList()
        entities.publishAlarms(alarms.value, sounds.value)
    }

    @Test
    fun `a state is published when it changes and once more on connecting`() {
        entities.setState(Keys.LOCK, "LOCKED")
        assertEquals("nowhere to send it to yet", 0, sent.size)
        start()
        assertEquals("LOCKED", kept[t.state(Keys.LOCK)])
        sent.clear()
        entities.setState(Keys.LOCK, "LOCKED")
        assertEquals(0, sent.size)
        entities.setState(Keys.LOCK, "UNLOCKED")
        assertEquals(listOf(t.state(Keys.LOCK) to "UNLOCKED"), sent)
    }

    @Test
    fun `the tablet is online only after its entities are there`() {
        start()
        val online = sent.indexOf(t.availability to "online")
        assertTrue(online > sent.indexOfLast { it.first.startsWith("homeassistant/") })
        assertTrue(kept.keys.containsAll(listOf(t.config, t.alarms, t.timers)))
    }

    @Test
    fun `nothing of a hidden sensor leaves the tablet, and what the broker had of it goes`() {
        entities.setState(Keys.BATTERY, "80")
        entities.setState(Keys.TIMERS_ACTIVE, "0")
        start(config.copy(hiddenEntities = setOf(Keys.BATTERY, Keys.TIMERS_ACTIVE)))
        entities.setState(Keys.BATTERY, "79")
        entities.publishTimers(listOf(KioTimer.started("pasta", "Pasta", 60_000, EPOCH)))
        assertEquals("", sent.last { it.first == t.state(Keys.BATTERY) }.second)
        assertFalse(sent.any { "79" == it.second || "Pasta" in it.second })
        assertEquals("", sent.last { it.first == t.timers }.second)
        // Shown again, it has its present value.
        entities.configure(config)
        entities.announce()
        assertEquals("79", kept[t.state(Keys.BATTERY)])
        assertTrue("Pasta" in kept.getValue(t.timers))
    }

    @Test
    fun `movement is withheld while its detection is off`() {
        entities.setState(Keys.MOTION, "ON")
        start(config.copy(motionEnabled = false))
        assertNull(kept[t.state(Keys.MOTION)])
    }

    private val signing = config.copy(signedOnly = true, signatureChecked = true)

    private fun announced(component: String, name: String) =
        Json.parseToJsonElement(kept.getValue("${Discovery.PREFIX}/$component/${t.node}/$name/config")).jsonObject.mapValues { it.value.toString() }

    /** What Home Assistant's template computes: the signature covers the text in front of it. */
    private fun fits(topic: String, payload: String, key: String): Boolean {
        val text = payload.dropLast(72)
        val time = Regex("\"t\":(\\d+)$").find(text)!!.groupValues[1].toLong()
        return payload.takeLast(72) == ",\"s\":\"${Signature.mac(key, topic, time, text)}\"}"
    }

    @Test
    fun `lock, movement and calls go out signed as well, and their entities believe only that`() {
        key = Signature.newKey()
        entities.setState(Keys.CALLER, "Door \"1\"\n")
        entities.setState(Keys.BATTERY, "80")
        start(signing)
        for (name in Keys.SIGNED_STATES) entities.setState(name, "a")
        for (name in Keys.SIGNED_STATES) {
            assertEquals("a", kept[t.state(name)])
            assertTrue(name, fits(t.signedState(name), kept.getValue(t.signedState(name)), key))
        }
        assertNull(kept[t.signedState(Keys.BATTERY)])
        for ((component, name) in listOf("lock" to Keys.LOCK, "binary_sensor" to Keys.MOTION, "sensor" to Keys.CALL, "sensor" to Keys.CALLER, "sensor" to Keys.CALL_OTHER)) {
            val entity = announced(component, name)
            assertEquals("\"${t.signedState(name)}\"", entity["state_topic"])
            assertTrue("kio_valid('${t.signedState(name)}'" in entity.getValue("value_template"))
        }
        assertEquals("\"${t.state(Keys.BATTERY)}\"", announced("sensor", Keys.BATTERY)["state_topic"])
    }

    @Test
    fun `the lists of alarms and timers go out signed as well, for other tablets`() {
        key = Signature.newKey()
        start(signing)
        publishAlarms(Alarm(id = "work", name = "Work", hour = 7, minute = 0))
        entities.publishTimers(listOf(KioTimer.started("pasta", "Pasta", 60_000, EPOCH)))
        assertTrue(fits(t.signedAlarms, kept.getValue(t.signedAlarms), key))
        assertTrue(fits(t.signedTimers, kept.getValue(t.signedTimers), key))
        assertEquals(Json.parseToJsonElement(kept.getValue(t.alarms)), Json.parseToJsonElement(kept.getValue(t.signedAlarms)).jsonObject["alarms"])
        assertEquals("{}", Json.parseToJsonElement(kept.getValue(t.signedAlarms)).jsonObject["deleted"].toString())
        marks = AlarmMarks(mapOf("work" to 5L), mapOf("old" to 3L))
        publishAlarms(Alarm(id = "work", name = "Work", hour = 7, minute = 0))
        val list = Json.parseToJsonElement(kept.getValue(t.signedAlarms)).jsonObject
        assertEquals("""{"work":5}{"old":3}""", "${list["changed"]}${list["deleted"]}")
        // A change is on its way: the list of before does not get its time.
        marks = AlarmMarks(mapOf("work" to 9L))
        sent.clear()
        entities.confirmSoon(after = 1_000)
        scope.advanceTimeBy(1_001)
        assertEquals("""{"work":5}""", Json.parseToJsonElement(kept.getValue(t.signedAlarms)).jsonObject["changed"].toString())
        assertTrue("Pasta" in kept.getValue(t.signedTimers))
        // Hidden, the timers leave no trace; without signatures neither list is left.
        entities.configure(signing.copy(hiddenEntities = setOf(Keys.TIMERS_ACTIVE)))
        entities.announce()
        assertNull(kept[t.signedTimers])
        assertTrue(t.signedAlarms in kept)
        entities.configure(config)
        entities.announce()
        assertNull(kept[t.signedAlarms])
        assertNull(kept[t.signedTimers])
    }

    @Test
    fun `every signed state has a later time than the one before, also within a millisecond`() {
        key = Signature.newKey()
        start(signing)
        sent.clear()
        for (value in listOf("LOCKED", "UNLOCKED", "LOCKED")) entities.setState(Keys.LOCK, value)
        entities.announce()
        val times = sent.filter { it.first == t.signedState(Keys.LOCK) }.map { Json.parseToJsonElement(it.second).jsonObject.getValue("t").toString().toLong() }
        assertEquals(4, times.size)
        assertEquals(times.distinct().sorted(), times)
    }

    @Test
    fun `a clock that was far ahead does not leave its times behind`() {
        key = Signature.newKey()
        start(signing)
        ahead = 3_600_000
        entities.setState(Keys.LOCK, "LOCKED")
        ahead = 0
        entities.setState(Keys.LOCK, "UNLOCKED")
        assertEquals("$EPOCH", Json.parseToJsonElement(kept.getValue(t.signedState(Keys.LOCK))).jsonObject.getValue("t").toString())
    }

    @Test
    fun `without a key that Home Assistant has shown to have, nothing is signed and nothing signed is left`() {
        entities.setState(Keys.LOCK, "LOCKED")
        key = Signature.newKey()
        start(signing)
        assertTrue(t.signedState(Keys.LOCK) in kept)
        for (without in listOf(signing.copy(signatureChecked = false), signing.copy(signedOnly = false))) {
            entities.configure(signing)
            entities.announce()
            entities.configure(without)
            entities.announce()
            assertNull(kept[t.signedState(Keys.LOCK)])
            assertEquals("\"${t.state(Keys.LOCK)}\"", announced("lock", Keys.LOCK)["state_topic"])
            assertNull(announced("lock", Keys.LOCK)["value_template"])
        }
        key = ""
        entities.configure(signing)
        entities.announce()
        assertNull(kept[t.signedState(Keys.LOCK)])
    }

    @Test
    fun `movement that is withheld is not told signed either`() {
        key = Signature.newKey()
        entities.setState(Keys.MOTION, "ON")
        start(signing)
        assertTrue(t.signedState(Keys.MOTION) in kept)
        entities.configure(signing.copy(motionEnabled = false))
        entities.announce()
        entities.setState(Keys.MOTION, "OFF")
        assertNull(kept[t.signedState(Keys.MOTION)])
    }

    @Test
    fun `another topic takes the signed states along`() {
        key = Signature.newKey()
        entities.setState(Keys.LOCK, "LOCKED")
        start(signing)
        val before = kept.keys
        assertEquals(emptySet<String>(), before - entities.moveTo(Topics("test1", "hall"), device).toSet())
    }

    @Test
    fun `an alarm brings its entities and takes them along, also from a broker that was away`() {
        start()
        publishAlarms(Alarm(id = "a", hour = 6, minute = 30, name = "Work"), Alarm(id = "b", hour = 7, minute = 0))
        val of = { id: String -> kept.keys.filter { it.startsWith("homeassistant/") && "alarm_$id" in it || it == t.state(Keys.alarm(id)) || it == t.state(Keys.wakeSound(id)) } }
        assertTrue(of("a").size >= 3)
        assertTrue(kept.values.any { "Wecker Work" in it })
        assertTrue("without a name it has its id", kept.values.any { "Wecker b" in it })
        assertEquals("Default", kept[t.state(Keys.wakeSound("a"))])

        sent.clear()
        publishAlarms(Alarm(id = "b", hour = 7, minute = 0))
        val gone = sent.filter { it.second.isEmpty() }.map { it.first }.toSet()
        assertEquals(4, gone.size)
        assertTrue(gone.all { "a" in it })
        assertFalse("what did not change is not sent again", sent.any { it.first.startsWith("homeassistant/") && it.second.isNotEmpty() })

        sent.clear()
        entities.announce()
        assertEquals(gone, sent.filter { it.second.isEmpty() && it.first in gone }.map { it.first }.toSet())
        sent.clear()
        entities.announce()
        assertFalse("once is enough", sent.any { it.second.isEmpty() && it.first in gone })
    }

    @Test
    fun `the entities of an alarm come before their states`() {
        start()
        sent.clear()
        publishAlarms(Alarm(id = "a", hour = 6, minute = 30))
        assertTrue(sent.indexOfLast { it.first.startsWith("homeassistant/") } < sent.indexOfFirst { it.first == t.state(Keys.wakeSound("a")) })
    }

    @Test
    fun `an alarm that was deleted and made again is not cleared`() {
        start()
        publishAlarms(Alarm(id = "a", hour = 6, minute = 30))
        publishAlarms()
        publishAlarms(Alarm(id = "a", hour = 8, minute = 0))
        entities.announce()
        assertEquals("ON", kept[t.state(Keys.alarm("a"))])
    }

    @Test
    fun `another topic takes back all that was kept under the old one`() {
        start()
        publishAlarms(Alarm(id = "a", hour = 6, minute = 30))
        entities.setState(Keys.LOCK, "LOCKED")
        val before = kept.keys
        assertEquals("the same place", emptyList<String>(), entities.moveTo(Topics("test1"), device))
        val retired = entities.moveTo(Topics("test1", "hall"), device).toSet()
        assertEquals(emptySet<String>(), before - retired)
        sent.clear()
        entities.announce()
        assertTrue(sent.none { it.first in before })
        entities.disconnect()
        sent.clear()
        entities.setState(Keys.LOCK, "UNLOCKED")
        entities.announce()
        assertEquals(0, sent.size)
    }

    @Test
    fun `the light is made anew when it begins or ends to sign`() {
        start()
        assertFalse(sent.any { it == Discovery.lightTopic(t) to "" })
        sent.clear()
        entities.configure(config.copy(signedOnly = true))
        entities.announce()
        val light = sent.filter { it.first == Discovery.lightTopic(t) }.map { it.second.isEmpty() }
        assertEquals(listOf(true, false), light)
        sent.clear()
        entities.announce()
        assertEquals(1, sent.count { it.first == Discovery.lightTopic(t) })
    }

    @Test
    fun `the check of the signature is offered only with a key, the player only where there is one`() {
        start()
        val plain = kept.keys
        key = "ab".repeat(32)
        player = true
        entities.announce()
        val more = kept.keys - plain
        assertTrue(more.any { Keys.CHECK_SIGNATURE in it })
        assertTrue(more.any { Keys.PLAYER_START in it })
        assertFalse("the key itself is never sent", sent.any { key in it.second })
    }

    @Test
    fun `however often Home Assistant says it has started, it is told all at most every ten seconds`() {
        fun announced() = sent.count { it == t.availability to "online" }
        entities.configure(config)
        entities.moveTo(t, device)
        repeat(50) { entities.announceSoon() }
        assertEquals(1, announced())
        scope.advanceTimeBy(9_999)
        assertEquals(1, announced())
        scope.advanceTimeBy(2)
        assertEquals("the last one is not forgotten", 2, announced())
        scope.advanceTimeBy(60_000)
        assertEquals(2, announced())
        entities.announceSoon()
        assertEquals(3, announced())
        entities.announceSoon()
        connected = false
        scope.advanceTimeBy(20_000)
        assertEquals("not without a connection", 3, announced())
        connected = true
        entities.announceSoon()
        assertEquals(4, announced())
    }

    /** Topics that something was sent to, without what was there before. */
    private fun sentSince(act: () -> Unit): List<String> {
        sent.clear()
        act()
        return sent.map { it.first }
    }

    private val signedAgain by lazy { listOf(t.availability, t.signedState(Keys.LOCK), t.signedState(Keys.CALL), t.signedAlarms, t.signedTimers) }

    @Test
    fun `an offline from somebody else is answered with the signed states only, once for many`() {
        key = Signature.newKey()
        for (name in listOf(Keys.LOCK, Keys.CALL, Keys.MOTION, Keys.BATTERY)) entities.setState(name, "a")
        start(signing.copy(motionEnabled = false))
        assertEquals(emptyList<String>(), sentSince {
            repeat(5) { entities.confirmSoon(after = 1_000) }
            scope.advanceTimeBy(999)
        })
        assertEquals(signedAgain.toSet(), sentSince { scope.advanceTimeBy(2) }.toSet())
        assertEquals("the states come after the tablet is there again", t.availability to "online", sent.first())
        assertEquals(5, sent.size)
        assertTrue(fits(t.signedState(Keys.LOCK), kept.getValue(t.signedState(Keys.LOCK)), key))
        assertEquals("at most every ten seconds", emptyList<String>(), sentSince {
            entities.confirmSoon(after = 1_000)
            scope.advanceTimeBy(9_000)
        })
        assertEquals(5, sentSince { scope.advanceTimeBy(1_001) }.size)
    }

    @Test
    fun `signed states are told again every five minutes, later than before`() {
        key = Signature.newKey()
        entities.setState(Keys.LOCK, "LOCKED")
        entities.setState(Keys.CALL, "idle")
        start(signing)
        val first = kept.getValue(t.signedState(Keys.LOCK))
        val job = scope.launch { entities.keepConfirming() }
        scope.runCurrent()
        assertEquals(emptyList<String>(), sentSince { scope.advanceTimeBy(299_999) })
        assertEquals(signedAgain.toSet(), sentSince { scope.advanceTimeBy(2) }.toSet())
        val second = kept.getValue(t.signedState(Keys.LOCK))
        assertTrue(fits(t.signedState(Keys.LOCK), second, key))
        assertTrue("LOCKED" in second && second != first)
        connected = false
        assertEquals("not without a connection", emptyList<String>(), sentSince { scope.advanceTimeBy(300_000) })
        connected = true
        assertEquals(5, sentSince { scope.advanceTimeBy(300_000) }.size)
        job.cancel()
    }

    @Test
    fun `without signatures only the presence is confirmed`() {
        entities.setState(Keys.LOCK, "LOCKED")
        start()
        assertEquals(listOf(t.availability), sentSince {
            entities.confirmSoon(after = 1_000)
            scope.advanceTimeBy(1_001)
        })
    }

    @Test
    fun `the next timer is the first that runs`() {
        start()
        val paused = KioTimer("a", "", 60_000, EPOCH + 1_000, pausedLeft = 1_000)
        val ringing = KioTimer("b", "", 60_000, EPOCH - 1_000, ringing = true)
        entities.publishTimers(listOf(paused, ringing))
        assertEquals("None", kept[t.state(Keys.NEXT_TIMER)])
        assertEquals("2", kept[t.state(Keys.TIMERS_ACTIVE)])
        entities.publishTimers(listOf(paused, KioTimer("c", "", 60_000, EPOCH + 50_000), KioTimer("d", "", 60_000, EPOCH + 30_000)))
        assertEquals(EPOCH + 30_000, java.time.OffsetDateTime.parse(kept[t.state(Keys.NEXT_TIMER)]).toInstant().toEpochMilli())
    }

    @Test
    fun `the sleep timer is counted down by the minute`() {
        start()
        val job = scope.launch { entities.publishSleepTimer(EPOCH + 150_000) }
        scope.runCurrent()
        val left = { kept[t.state(Keys.SLEEP_TIMER)] }
        assertEquals("3", left())
        scope.advanceTimeBy(30_010)
        assertEquals("2", left())
        scope.advanceTimeBy(60_000)
        assertEquals("1", left())
        scope.advanceTimeBy(60_000)
        assertEquals("0", left())
        assertTrue(job.isCompleted)
        scope.launch { entities.publishSleepTimer(null) }
        scope.runCurrent()
        assertEquals("0", left())
    }

    @Test
    fun `the settings show as states, without a value for what Android decides`() {
        start()
        entities.publishSettings(config.copy(clockLines = listOf("one")))
        assertEquals("one", kept[t.state(Keys.clockLine(1))])
        assertEquals("", sent.last { it.first == t.state(Keys.clockLine(2)) }.second)
        assertEquals("None", kept[t.state(Keys.SCREEN_TIMEOUT)])
        entities.publishSettings(config.copy(screenTimeoutSeconds = 0))
        assertEquals("0", kept[t.state(Keys.SCREEN_TIMEOUT)])
    }

    private companion object {
        const val EPOCH = 1_800_000_000_000L
    }
}
