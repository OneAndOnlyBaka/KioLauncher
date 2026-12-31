// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicsTest {
    private val topics = Topics("abcd1234")
    private val renamed = Topics("abcd1234", "Kitchen_1")
    private val device = DeviceInfo("abcd1234", "Kitchen", "Maker", "Model", "1.0")
    private val everything = SensorCaps(light = true, proximity = true, temperature = true, humidity = true, pressure = true, motion = true)

    /** Whether the MQTT filter [filter] takes [topic]: `#` stands for the rest, `+` for one level. */
    private fun matches(filter: String, topic: String): Boolean {
        val wanted = filter.split('/')
        val given = topic.split('/')
        for ((index, level) in wanted.withIndex()) {
            if (level == "#") return true
            if (index >= given.size || (level != "+" && level != given[index])) return false
        }
        return wanted.size == given.size
    }

    private fun heard(t: Topics, topic: String) = t.subscriptions.any { matches(it, topic) }

    private fun published(t: Topics) = listOf(
        t.availability, t.state("battery"), t.commandError, t.announceError, t.announceResult, t.signedAlarms, t.signedTimers, t.notifyResponse, t.config, t.configError,
        t.alarmError, t.alarmEvent, t.alarms, t.timerEvent, t.timers,
    )

    @Test
    fun anIdIsFourToThirtyTwoSmallLettersAndDigits() {
        for (id in listOf("abcd", "0000", "a1b2c3d4", "a".repeat(32))) assertTrue(id, Topics.isValidDeviceId(id))
        for (id in listOf("", "abc", "a".repeat(33), "ABCD", "abcD", "ab cd", "abcd ", " abcd", "abcd\n", "ab/cd", "ab+cd", "ab#cd", "ab_cd", "ab-cd", "äbcd", "١٢٣٤", "abcd\u0000")) {
            assertFalse(id, Topics.isValidDeviceId(id))
        }
    }

    @Test
    fun aBeginningOfOnesOwnIsOneLevelThatBelongsToNobodyElse() {
        for (prefix in listOf("", "k", "kitchen", "Kitchen_1-a", "-", "_", "a".repeat(64), "kiolauncher2", "homeassistant_")) assertTrue(prefix, Topics.isValidPrefix(prefix))
        for (prefix in listOf("a".repeat(65), "homeassistant", "kiolauncher", " ", "a b", "kitchen ", "kitchen\n", "a/b", "/a", "a/", "#", "+", "a#", "\$SYS", "küche", "a.b", "a\u0000")) {
            assertFalse(prefix, Topics.isValidPrefix(prefix))
        }
    }

    @Test
    fun everyTopicIsBelowTheTabletsOwnBeginning() {
        for (t in listOf(topics, renamed)) {
            for (topic in published(t) + t.subscriptions.filter { it != Topics.HA_STATUS } + t.command("lock")) {
                assertTrue(topic, topic.startsWith(t.base + "/"))
            }
        }
        assertEquals("kiolauncher/abcd1234", topics.base)
        assertEquals("kiolauncher_abcd1234", topics.node)
        assertEquals("Kitchen_1", renamed.base)
        assertEquals("Kitchen_1", renamed.node)
    }

    /** Otherwise the launcher would take its own answers for commands. Only to [Topics.availability] it listens, to contradict others. */
    @Test
    fun theLauncherDoesNotListenToWhatItSaysItself() {
        for (t in listOf(topics, renamed)) {
            for (topic in published(t) - t.availability) assertFalse(topic, heard(t, topic))
            for ((_, payload) in Discovery.messages(t, device, everything, player = true, signature = true)) {
                val entity = Json.parseToJsonElement(payload) as JsonObject
                for (key in listOf("state_topic", "json_attributes_topic")) {
                    (entity[key] as? JsonPrimitive)?.content?.let { assertFalse(it, heard(t, it)) }
                }
            }
        }
    }

    /** A filter that took what another takes too would deliver a command twice. */
    @Test
    fun noCommandIsHeardTwice() {
        for (t in listOf(topics, renamed)) {
            assertEquals(t.subscriptions.size, t.subscriptions.toSet().size)
            val heardBy = listOf(t.command("lock"), t.command("a/b"), t.configSet, t.notify, t.announce, t.alarmSet, t.alarmVacation, t.alarmCommand, t.timerSet, t.timerCommand, t.callCommand, t.availability, Topics.HA_STATUS)
            for (topic in heardBy) assertEquals(topic, 1, t.subscriptions.count { matches(it, topic) })
        }
    }

    @Test
    fun everyEntityThatSendsSendsToATopicTheLauncherListensTo() {
        for (t in listOf(topics, renamed)) {
            val entities = Discovery.messages(t, device, everything, player = true, signature = true, signed = true) +
                Discovery.alarmSwitch(t, device, "work_1", "Work") + Discovery.alarmSound(t, device, "work_1", "Work", "Work sound", listOf("Default"))
            var sending = 0
            for ((topic, payload) in entities) {
                val command = ((Json.parseToJsonElement(payload) as JsonObject)["command_topic"] as? JsonPrimitive)?.content ?: continue
                assertTrue("$topic sends to $command", heard(t, command))
                sending++
            }
            assertTrue(sending > 30)
        }
    }

    @Test
    fun theKeyOfACommandIsWhatFollowsSetOfThisTablet() {
        assertEquals("lock", topics.commandKey("kiolauncher/abcd1234/set/lock"))
        assertEquals("alarm_work_1", topics.commandKey(topics.command("alarm_work_1")))
        assertEquals("lock", renamed.commandKey("Kitchen_1/set/lock"))
        for (topic in listOf(
            "", "lock", "kiolauncher/abcd1234/set", "kiolauncher/abcd1234/set/", "kiolauncher/abcd1234/state/lock", "kiolauncher/abcd12345/set/lock",
            "kiolauncher/abcd123/set/lock", "kiolauncher/ABCD1234/set/lock", "/kiolauncher/abcd1234/set/lock", "x/kiolauncher/abcd1234/set/lock",
            "kiolauncher/abcd1234/config/set", "kiolauncher/abcd1234//set/lock", "Kitchen_1/set/lock", "homeassistant/status",
        )) {
            assertNull(topic, topics.commandKey(topic))
        }
        assertNull(renamed.commandKey("kiolauncher/abcd1234/set/lock"))
        assertNull(renamed.commandKey("Kitchen_12/set/lock"))
        assertNull(renamed.commandKey("kitchen_1/set/lock"))
    }

    /** Two tablets whose ids begin alike, or one named like the beginning of another, do not hear each other. */
    @Test
    fun tabletsDoNotHearEachOther() {
        val pairs = listOf(Topics("abcd") to Topics("abcd1"), Topics("abcd", "kitchen") to Topics("abcd", "kitchen2"), Topics("abcd", "Kitchen") to Topics("abcd", "kitchen"))
        for ((one, other) in pairs) {
            for (topic in listOf(other.command("lock"), other.configSet, other.notify, other.announce, other.alarmSet, other.callCommand)) {
                assertFalse(topic, heard(one, topic))
                assertNull(topic, one.commandKey(topic))
            }
        }
    }

    @Test
    fun onlyTheCommandsOfTheEntitiesAreHeardAsAWhole() {
        assertEquals(listOf("kiolauncher/abcd1234/set/#"), topics.subscriptions.filter { '#' in it || '+' in it })
        assertEquals(topics.commandFilter, topics.subscriptions.first())
        assertEquals(15, topics.subscriptions.size)
    }
}
