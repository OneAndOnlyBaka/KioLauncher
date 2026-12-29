// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryBoundsTest {
    private val topics = Topics("abcd1234")
    private val device = DeviceInfo("abcd1234", "Kitchen", "Maker", "Model", "1.0")
    private val everything = SensorCaps(light = true, proximity = true, temperature = true, humidity = true, pressure = true, motion = true)

    private fun all(
        device: DeviceInfo = this.device, topics: Topics = this.topics, signed: Boolean = false, hidden: Set<String> = emptySet(),
        translate: (String) -> String? = { null },
    ) = Discovery.messages(topics, device, everything, player = true, hidden = hidden, translate = translate, signature = true, signed = signed)

    private fun parsed(messages: List<Pair<String, String>>) = messages.map { (topic, payload) -> topic to Json.parseToJsonElement(payload) as JsonObject }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.content

    @Test
    fun noTwoEntitiesShareATopicAnIdOrAName() {
        for (signed in listOf(false, true)) {
            val entities = parsed(all(signed = signed))
            assertEquals(entities.size, entities.map { it.first }.toSet().size)
            assertEquals(entities.size, entities.map { it.first.split('/')[1] + " " + it.second.text("unique_id") }.toSet().size)
            assertEquals(entities.size, entities.map { it.second.text("default_entity_id") }.toSet().size)
            assertEquals(entities.size, entities.map { it.first.split('/')[1] + " " + it.second.text("name") }.toSet().size)
        }
    }

    @Test
    fun everyTopicOfDiscoveryIsMadeOfPlainLevels() {
        for (t in listOf(topics, Topics("abcd1234", "Kitchen_1-a"))) {
            val alarms = listOf(Discovery.alarmSwitch(t, device, "work_1", "Work"), Discovery.alarmSound(t, device, "work_1", "Work", "Sound", listOf("a")))
            for ((topic, _) in all(topics = t) + alarms) assertTrue(topic, Regex("homeassistant/[a-z_]+/[A-Za-z0-9_-]+/[a-z0-9_]+/config").matches(topic))
            for (topic in Discovery.retired(t) + Discovery.lightTopic(t)) assertTrue(topic, Regex("homeassistant/[a-z_]+/[A-Za-z0-9_-]+/[a-z0-9_]+/config").matches(topic))
        }
    }

    @Test
    fun theKindOfAnEntityIsTheOneItsTopicNames() {
        for ((topic, entity) in parsed(all())) {
            val (_, component, node, key) = topic.split('/')
            assertEquals("kiolauncher_abcd1234", node)
            assertEquals("kiolauncher_abcd1234_$key", entity.text("unique_id"))
            assertTrue(topic, entity.text("default_entity_id")!!.startsWith("$component.kitchen_"))
        }
    }

    private val hostile = "K'}}{% raw %}\"\\\n{{ 1 }}<script>"

    /** Names come from the tablet's settings and from alarms set over MQTT. They are shown, and never part of a template or a topic. */
    @Test
    fun aNameIsNeverPartOfATemplateOrATopic() {
        val named = DeviceInfo("abcd1234", hostile, hostile, hostile, hostile)
        val entities = parsed(
            all(device = named, signed = true) +
                Discovery.alarmSwitch(topics, named, "work_1", hostile, hostile, signed = true) +
                Discovery.alarmSound(topics, named, "work_1", hostile, hostile, listOf(hostile), signed = true),
        )
        for ((topic, entity) in entities) {
            assertFalse(topic, topic.contains("K'"))
            for ((key, value) in entity) {
                val text = (value as? JsonPrimitive)?.content ?: continue
                if (key.endsWith("_template") || key.endsWith("_topic") || key == "unique_id") assertFalse("$topic $key", text.contains("raw") || text.contains("script"))
            }
            assertTrue(topic, Regex("[a-z_]+\\.[a-z0-9_]*").matches(entity.text("default_entity_id")!!))
            assertEquals(hostile, (entity["device"] as JsonObject).text("name"))
        }
        val sound = entities.last().second
        assertEquals(listOf(hostile), (sound["options"] as JsonArray).map { (it as JsonPrimitive).content })
        assertEquals(hostile, sound.text("name"))
    }

    @Test
    fun whatAnEntitySignsIsWrittenForItsOwnTopicOnly() {
        val entities = parsed(
            all(signed = true) + Discovery.alarmSwitch(topics, device, "work_1", "Work", signed = true) +
                Discovery.alarmSound(topics, device, "work_1", "Work", "Sound", listOf("a"), signed = true),
        )
        for ((topic, entity) in entities) {
            val command = entity.text("command_topic") ?: continue
            val templates = entity.filterKeys { it.startsWith("command_") && it.endsWith("_template") }.values.map { (it as JsonPrimitive).content }
            assertTrue(topic, templates.isNotEmpty())
            for (template in templates) {
                assertEquals(topic, listOf(command), Regex("kio_sign\\('([^']*)'").findAll(template).map { it.groupValues[1] }.toList())
            }
        }
    }

    @Test
    fun anUnsignedEntityCarriesNoTemplateThatSigns() {
        for ((topic, entity) in parsed(all(signed = false))) {
            if (topic.endsWith("/check_signature/config")) continue
            assertFalse(topic, entity.toString().contains("kio_sign"))
        }
    }

    @Test
    fun theLightIsAnnouncedWhereItIsTakenAwayWhenItsKindChanges() {
        assertTrue(Discovery.lightTopic(topics) in all().map { it.first })
        assertEquals("homeassistant/light/kiolauncher_abcd1234/display/config", Discovery.lightTopic(topics))
        assertEquals("homeassistant/light/Kitchen/display/config", Discovery.lightTopic(Topics("abcd1234", "Kitchen")))
        for (retired in Discovery.retired(topics)) assertFalse(retired, retired in all().map { it.first })
    }

    @Test
    fun hidingTakesAwayTheSensorAndNothingElse() {
        val shown = all().toMap()
        val catalog = Discovery.catalog(everything, player = true).map { it.first }
        assertEquals(catalog.size, catalog.toSet().size)
        for (key in catalog) {
            val hidden = all(hidden = setOf(key)).toMap()
            assertEquals(shown.keys.toList(), hidden.keys.toList())
            val changed = shown.keys.filter { shown[it] != hidden[it] }
            assertEquals(key, 1, changed.size)
            assertEquals(key, "", hidden[changed.single()])
            assertTrue(key, changed.single().endsWith("/$key/config"))
        }
    }

    @Test
    fun whatIsNoSensorCannotBeHidden() {
        val shown = all()
        val controls = parsed(shown).filter { it.first.split('/')[1] !in setOf("sensor", "binary_sensor") }.map { it.first.split('/')[3] }
        assertTrue(controls.size > 30)
        assertEquals(shown, all(hidden = controls.toSet() + setOf("signature", "check_signature", "", "nothing", "alarm_work_1")))
        assertEquals(emptySet<String>(), Discovery.withheld(controls.toSet() + setOf("signature", "", "nothing", "alarm_work_1", "BATTERY", " battery"), motionEnabled = true))
    }

    @Test
    fun withheldAreTheHiddenSensorsAndTheCameraWhileItIsOff() {
        assertEquals(setOf("motion"), Discovery.withheld(emptySet(), motionEnabled = false))
        assertEquals(emptySet<String>(), Discovery.withheld(emptySet(), motionEnabled = true))
        assertEquals(setOf("motion", "battery"), Discovery.withheld(setOf("battery", "lock"), motionEnabled = false))
        assertEquals(setOf("motion", "ip_address", "foreground_app", "timers_active"), Discovery.withheld(setOf("motion", "ip_address", "foreground_app", "timers_active"), motionEnabled = true))
    }

    @Test
    fun theCatalogDoesNotDependOnWhatIsHiddenAndFollowsTheHardware() {
        assertFalse(Discovery.catalog(SensorCaps(), player = false).any { it.first in setOf("illuminance", "proximity", "motion", "temperature", "humidity", "pressure") })
        val names = Discovery.catalog(everything, player = true) { key -> "<$key>" }
        assertTrue(names.all { (key, name) -> name == "<$key>" })
        assertTrue(Discovery.catalog(everything, player = true).none { it.second.isBlank() })
    }

    @Test
    fun anIdIsMadeOfSmallLettersDigitsAndStrokesInAnyLanguage() {
        val before = Locale.getDefault()
        try {
            for (tag in listOf("en-US", "tr-TR", "az-AZ", "lt-LT")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(tag, "istanbul_isik_i", Discovery.slug("İSTANBUL IŞIK I"))
                assertEquals(tag, "kuche_2", Discovery.slug("Küche 2"))
                assertEquals(tag, "title_case", Discovery.slug("TITLE Case"))
            }
        } finally {
            Locale.setDefault(before)
        }
        assertEquals("", Discovery.slug(""))
        assertEquals("", Discovery.slug(" \n\t_-_ "))
        assertEquals("", Discovery.slug("平板 😀"))
        assertEquals("a_b", Discovery.slug("__a__ -- __b__"))
        assertEquals("ecole_ete_a_o", Discovery.slug("École été å ö"))
        assertEquals("stra_e", Discovery.slug("Straße"))
        assertEquals("a_1", Discovery.slug("a\u0000\u00011"))
        assertEquals("x".repeat(5_000), Discovery.slug("X".repeat(5_000)))
    }

    @Test
    fun aTabletWithoutLatinLettersInItsNameStillGetsIds() {
        val entities = parsed(all(device = DeviceInfo("abcd1234", "平板", "", "", "")))
        assertEquals(entities.size, entities.map { it.second.text("default_entity_id") }.toSet().size)
        assertTrue(entities.all { Regex("[a-z_]+\\.[a-z0-9_]+").matches(it.second.text("default_entity_id")!!) })
    }

    @Test
    fun theEntitiesOfAnAlarmAreNamedAfterItsId() {
        val (switchTopic, switchPayload) = Discovery.alarmSwitch(topics, device, "work_1", "Work")
        val (soundTopic, soundPayload) = Discovery.alarmSound(topics, device, "work_1", "Work", "Work sound", listOf("Default", "Radio \"1\""))
        assertEquals("homeassistant/switch/kiolauncher_abcd1234/alarm_work_1/config", switchTopic)
        assertEquals("homeassistant/select/kiolauncher_abcd1234/wake_sound_work_1/config", soundTopic)
        val switch = Json.parseToJsonElement(switchPayload) as JsonObject
        val sound = Json.parseToJsonElement(soundPayload) as JsonObject
        assertEquals("kiolauncher/abcd1234/set/alarm_work_1", switch.text("command_topic"))
        assertEquals("kiolauncher/abcd1234/state/alarm_work_1", switch.text("state_topic"))
        assertEquals("kiolauncher/abcd1234/set/wake_sound_work_1", sound.text("command_topic"))
        assertEquals("Alarm Work", switch.text("name"))
        assertEquals("switch.kitchen_alarm_work", switch.text("default_entity_id"))
        assertEquals("select.kitchen_alarm_work_sound", sound.text("default_entity_id"))
        assertEquals(listOf("Default", "Radio \"1\""), (sound["options"] as JsonArray).map { (it as JsonPrimitive).content })
    }

    /** The switch of an alarm and the choice of its sound must not be taken for each other, whatever the alarm is called. */
    @Test
    fun noAlarmIdMakesTheKeyOfAnotherEntity() {
        val fixed = all().map { it.first.split('/')[3] }.toSet()
        for (id in listOf("event", "s_paused_until", "sound", "wake_sound_x", "alarm_x", "1", "_", "a".repeat(24))) {
            val switch = Keys.alarm(id)
            val sound = Keys.wakeSound(id)
            assertFalse(switch, switch.startsWith(Keys.WAKE_SOUND_PREFIX))
            assertFalse(sound, sound.startsWith(Keys.ALARM_PREFIX))
            // An entity of another kind may have the same key; one of the same kind may not.
            val kinds = parsed(all()).filter { it.first.split('/')[3] in setOf(switch, sound) }.map { it.first.split('/')[1] }
            assertFalse(id, "switch" in kinds && switch in fixed)
            assertFalse(id, "select" in kinds && sound in fixed)
        }
        assertEquals(1, (1..Keys.CLOCK_LINES).map(Keys::clockLine).count { it == "clock_line_1" })
    }
}
