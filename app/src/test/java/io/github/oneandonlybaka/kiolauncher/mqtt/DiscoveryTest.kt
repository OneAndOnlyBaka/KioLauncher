// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private val topics = Topics("ab12cd34")
    private val device = DeviceInfo("ab12cd34", "Desk tablet", "Acme", "Tab 8", "0.1.0")

    private fun byTopic(caps: SensorCaps = SensorCaps()) = Discovery.messages(topics, device, caps).toMap()

    @Test
    fun motionSensorOnlyWithCameraAndRemovedWhenHidden() {
        val topic = "homeassistant/binary_sensor/kiolauncher_ab12cd34/motion/config"
        assertNull(byTopic()[topic])
        assertTrue(byTopic(SensorCaps(motion = true))[topic]!!.contains("\"device_class\":\"motion\""))
        val hidden = Discovery.messages(topics, device, SensorCaps(motion = true), hidden = setOf(Keys.MOTION)).toMap()
        assertEquals("", hidden[topic])
    }

    private fun parsed(messages: List<Pair<String, String>>) =
        messages.filter { it.second.isNotEmpty() }.associate { it.first to Json.parseToJsonElement(it.second).jsonObject }

    @Test
    fun nothingIsSignedUnlessAskedFor() {
        val all = parsed(Discovery.messages(topics, device, SensorCaps()))
        assertTrue(all.values.none { "command_template" in it || "command_on_template" in it })
        assertEquals("json", all["homeassistant/light/kiolauncher_ab12cd34/display/config"]!!["schema"]!!.jsonPrimitive.content)
        // Without a key there is nothing to try it with.
        assertTrue(all.keys.none { "signature" in it })
    }

    @Test
    fun theKeyCanBeTriedBeforeSignaturesAreAskedFor() {
        val all = parsed(Discovery.messages(topics, device, SensorCaps(), signature = true))
        val check = all["homeassistant/button/kiolauncher_ab12cd34/check_signature/config"]!!
        assertEquals(
            "{% from 'kiolauncher.jinja' import kio_sign %}{{ kio_sign('kiolauncher/ab12cd34/set/check_signature', value) }}",
            check["command_template"]!!.jsonPrimitive.content,
        )
        val answer = all["homeassistant/sensor/kiolauncher_ab12cd34/signature/config"]!!
        assertTrue(answer["value_template"]!!.jsonPrimitive.content.contains("kio_valid('kiolauncher/ab12cd34/state/signature', value, 0)"))
        assertEquals(2, all.values.count { "command_template" in it || "value_template" in it })
        // The sensor is not one of those that can be kept from Home Assistant: it is how the key is tried.
        assertFalse(Discovery.catalog(SensorCaps(), player = true).any { it.first == Keys.SIGNATURE })
    }

    @Test
    fun everythingThatSendsSignsOnceAskedFor() {
        val all = parsed(Discovery.messages(topics, device, SensorCaps(), player = true, signature = true, signed = true)) +
            parsed(listOf(Discovery.alarmSwitch(topics, device, "a", "Work", signed = true), Discovery.alarmSound(topics, device, "a", "Work", "x", listOf("y"), signed = true)))
        val sending = all.filterValues { "command_topic" in it }
        assertTrue(sending.size > 20)
        for ((topic, entity) in sending) {
            val command = entity["command_topic"]!!.jsonPrimitive.content
            val template = (entity["command_template"] ?: entity["command_on_template"])?.jsonPrimitive?.content
            assertTrue(topic, template != null && template.contains("kio_sign('$command', "))
        }
        // The light writes its command itself, in the tablet's percent.
        val light = all["homeassistant/light/kiolauncher_ab12cd34/display/config"]!!
        assertEquals("template", light["schema"]!!.jsonPrimitive.content)
        assertTrue(light["command_on_template"]!!.jsonPrimitive.content.contains("brightness=((brightness / 2.55) | round | int)"))
        assertTrue(light["command_off_template"]!!.jsonPrimitive.content.contains("{'state': 'OFF'}"))
        assertFalse("brightness_scale" in light)
        // The entity stays the same one.
        val plain = parsed(Discovery.messages(topics, device, SensorCaps()))["homeassistant/light/kiolauncher_ab12cd34/display/config"]!!
        assertEquals(plain["unique_id"], light["unique_id"])
        assertEquals(plain["default_entity_id"], light["default_entity_id"])
    }

    @Test
    fun soundOfAnAlarmIsAChoiceOfItsOwn() {
        val (topic, payload) = Discovery.alarmSound(topics, device, "sound_x", "Work", "Wecker Work: Klang", listOf("Standard", "Radio \"1\""))
        assertEquals("homeassistant/select/kiolauncher_ab12cd34/wake_sound_sound_x/config", topic)
        val json = Json.parseToJsonElement(payload).jsonObject
        assertEquals(listOf("Standard", "Radio \"1\""), json["options"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("kiolauncher/ab12cd34/set/wake_sound_sound_x", json["command_topic"]!!.jsonPrimitive.content)
        assertFalse(Keys.wakeSound("x").startsWith(Keys.ALARM_PREFIX))
    }

    @Test
    fun topicsFollowTheScheme() {
        assertEquals("kiolauncher/ab12cd34/state/battery", topics.state("battery"))
        assertEquals("kiolauncher/ab12cd34/set/mode", topics.command("mode"))
        assertEquals("mode", topics.commandKey("kiolauncher/ab12cd34/set/mode"))
        assertNull(topics.commandKey("kiolauncher/other/set/mode"))
        assertNull(topics.commandKey("kiolauncher/ab12cd34/set/"))
        assertTrue(Topics.isValidDeviceId("ab12cd34"))
        assertFalse(Topics.isValidDeviceId("a/b"))
        assertFalse(Topics.isValidDeviceId("AB#"))
    }

    @Test
    fun theLauncherListensToItsOwnTopicsAndHomeAssistantsStatus() {
        assertEquals(
            listOf(
                "kiolauncher/ab12cd34/set/#", "kiolauncher/ab12cd34/config/set", "kiolauncher/ab12cd34/notify",
                "homeassistant/status", "kiolauncher/ab12cd34/availability", "kiolauncher/ab12cd34/alarm/set",
                "kiolauncher/ab12cd34/alarm/vacation", "kiolauncher/ab12cd34/alarm/command",
                "kiolauncher/ab12cd34/timer/set", "kiolauncher/ab12cd34/timer/command", "kiolauncher/ab12cd34/announce",
                "kiolauncher/ab12cd34/call/command", "kiolauncher/ab12cd34/clock/item", "kiolauncher/ab12cd34/intercom/command",
                "kiolauncher/ab12cd34/numbers/propose",
            ),
            topics.subscriptions,
        )
    }

    @Test
    fun everyEntityIsValidJsonWithDeviceAndAvailability() {
        val all = byTopic(SensorCaps(true, true, true, true, true))
        assertTrue(all.size > 15)
        val ids = HashSet<String>()
        for ((topic, payload) in all) {
            assertTrue(topic, topic.startsWith("homeassistant/") && topic.endsWith("/config"))
            val json = Json.parseToJsonElement(payload).jsonObject
            assertEquals("kiolauncher/ab12cd34/availability", json["availability_topic"]!!.jsonPrimitive.content)
            assertTrue("unique ids must not repeat", ids.add(json["unique_id"]!!.jsonPrimitive.content))
            val dev = json["device"]!!.jsonObject
            assertEquals("kiolauncher_ab12cd34", dev["identifiers"]!!.jsonArray[0].jsonPrimitive.content)
            assertEquals("Desk tablet", dev["name"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun modeSelectHasBothOptionsAndTopics() {
        val json = Json.parseToJsonElement(
            byTopic().getValue("homeassistant/select/kiolauncher_ab12cd34/mode/config"),
        ).jsonObject
        assertEquals(listOf("wall", "desk"), json["options"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("kiolauncher/ab12cd34/set/mode", json["command_topic"]!!.jsonPrimitive.content)
        assertEquals("kiolauncher/ab12cd34/state/mode", json["state_topic"]!!.jsonPrimitive.content)
    }

    @Test
    fun hardwareSensorsOnlyWhenPresent() {
        val none = byTopic()
        assertFalse(none.keys.any { it.contains("/illuminance/") || it.contains("/proximity/") || it.contains("/pressure/") })
        val light = byTopic(SensorCaps(light = true))
        assertTrue(light.containsKey("homeassistant/sensor/kiolauncher_ab12cd34/illuminance/config"))
        assertFalse(light.keys.any { it.contains("/proximity/") })
    }

    @Test
    fun namesWithQuotesAreEscaped() {
        val odd = Discovery.messages(topics, device.copy(name = "Tom's \"desk\""), SensorCaps())
        val json = Json.parseToJsonElement(odd.first().second).jsonObject
        assertEquals("Tom's \"desk\"", json["device"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun hiddenSensorsAreAnnouncedAsRemoved() {
        val all = Discovery.messages(topics, device, SensorCaps(light = true), hidden = setOf("illuminance", "mode")).toMap()
        assertEquals("", all["homeassistant/sensor/kiolauncher_ab12cd34/illuminance/config"])
        assertTrue(all["homeassistant/sensor/kiolauncher_ab12cd34/battery/config"]!!.isNotEmpty())
        // only sensors can be hidden, controls stay
        assertTrue(all["homeassistant/select/kiolauncher_ab12cd34/mode/config"]!!.isNotEmpty())
    }

    @Test
    fun onlySensorsAreWithheld() {
        assertEquals(setOf("last_touch"), Discovery.withheld(setOf("last_touch", "lock", "mode", "nonsense"), motionEnabled = true))
        assertEquals(setOf("proximity", "motion"), Discovery.withheld(setOf("proximity"), motionEnabled = false))
        assertEquals(emptySet<String>(), Discovery.withheld(emptySet(), motionEnabled = true))
    }

    @Test
    fun catalogListsSensorsOnly() {
        val catalog = Discovery.catalog(SensorCaps(light = true), player = false).toMap()
        assertEquals("Illuminance", catalog["illuminance"])
        assertEquals("Last touch", catalog["last_touch"])
        assertFalse("mode" in catalog)
        assertFalse("proximity" in catalog)
    }

    /** Home Assistant keeps entities by these topics: a changed or missing one is a lost entity. */
    @Test
    fun entitiesAreAnnouncedUnderTheseTopicsInThisOrder() {
        val everything = SensorCaps(light = true, proximity = true, temperature = true, humidity = true, pressure = true, motion = true)
        val announced = Discovery.messages(topics, device, everything, player = true).map { (topic, _) ->
            topic.removePrefix("homeassistant/").removeSuffix("/config").replace("/kiolauncher_ab12cd34/", "/")
        }
        assertEquals(
            listOf(
                "select/mode", "text/dashboard_url", "button/reload_dashboard", "notify/announce", "text/dashboard_view",
                "sensor/page",
                "button/show_dashboard", "button/show_apps", "button/show_clock", "button/show_back", "text/background",
                "button/reload_background", "lock/lock", "switch/night_mode", "text/clock_line_1", "text/clock_line_2",
                "text/clock_line_3", "text/weather_entity", "text/player_entity",
                "select/clock_style", "select/clock_color", "select/forest_color", "select/color_theme",
                "select/rest_display", "number/screen_timeout", "number/idle_dim", "number/idle_rest",
                "binary_sensor/audio_playing", "button/player_start", "button/player_stop", "button/assist",
                "sensor/assist_state", "sensor/call", "sensor/caller", "sensor/call_other", "sensor/phone",
                "button/call_answer", "button/call_hang_up", "sensor/intercom", "event/intercom_event", "sensor/next_alarm", "sensor/alarms_paused_until", "event/alarm_event",
                "sensor/timers_active", "sensor/next_timer", "event/timer_event", "number/sleep_timer", "event/notify_response", "sensor/battery",
                "binary_sensor/charging", "sensor/power_source", "sensor/battery_temperature", "sensor/battery_health",
                "light/display", "number/volume_media", "number/volume_alarm", "number/volume_notification",
                "sensor/last_touch", "binary_sensor/accessibility", "sensor/illuminance", "binary_sensor/proximity",
                "binary_sensor/motion", "sensor/temperature", "sensor/humidity", "sensor/pressure", "sensor/wifi_signal",
                "sensor/ip_address", "sensor/storage_free", "sensor/memory_free", "sensor/last_boot", "sensor/version",
                "sensor/foreground_app",
            ),
            announced,
        )
        val optional = setOf(
            "button/player_start", "button/player_stop", "sensor/illuminance", "binary_sensor/proximity",
            "binary_sensor/motion", "sensor/temperature", "sensor/humidity", "sensor/pressure",
        )
        val plain = Discovery.messages(topics, device, SensorCaps()).map { (topic, _) ->
            topic.removePrefix("homeassistant/").removeSuffix("/config").replace("/kiolauncher_ab12cd34/", "/")
        }
        assertEquals(announced - optional, plain)
    }

    @Test
    fun aPrefixOfOnesOwnMovesEveryTopicButKeepsTheEntities() {
        val own = Topics("ab12cd34", prefix = "kitchen")
        val before = Discovery.messages(topics, device, SensorCaps(light = true), player = true)
        val after = Discovery.messages(own, device, SensorCaps(light = true), player = true)
        assertEquals(before.size, after.size)
        for ((old, new) in before.zip(after)) {
            assertEquals(old.first.replace("/kiolauncher_ab12cd34/", "/kitchen/"), new.first)
            assertEquals(old.second.replace("kiolauncher/ab12cd34/", "kitchen/"), new.second)
        }
        assertTrue((own.subscriptions - Topics.HA_STATUS).all { it.startsWith("kitchen/") })
        assertEquals("homeassistant/switch/kitchen/alarm_x/config", Discovery.alarmSwitch(own, device, "x", "Work").first)
        assertEquals("mode", own.commandKey("kitchen/set/mode"))
    }

    @Test
    fun namesFollowTheLanguageButIdsDoNot() {
        fun battery(translate: (String) -> String?) = Json.parseToJsonElement(
            Discovery.messages(topics, device, SensorCaps(), translate = translate).toMap()
                .getValue("homeassistant/sensor/kiolauncher_ab12cd34/battery/config"),
        ).jsonObject
        val english = battery { null }
        val german = battery { if (it == Keys.BATTERY) "Akku" else null }
        assertEquals("Battery", english["name"]!!.jsonPrimitive.content)
        assertEquals("Akku", german["name"]!!.jsonPrimitive.content)
        for (key in listOf("unique_id", "default_entity_id", "state_topic")) assertEquals(english[key], german[key])
        assertEquals("sensor.desk_tablet_battery", german["default_entity_id"]!!.jsonPrimitive.content)
        assertEquals("Akku", Discovery.catalog(SensorCaps(), false) { if (it == Keys.BATTERY) "Akku" else null }.toMap()["battery"])
    }

    @Test
    fun everyEntityHasATranslatedName() {
        val everything = SensorCaps(light = true, proximity = true, temperature = true, humidity = true, pressure = true, motion = true)
        val keys = Discovery.messages(topics, device, everything, player = true).map { it.first.split("/")[3] }
        assertEquals(emptyList<String>(), keys.filter { it !in EntityNames.NAMES && !it.startsWith(Keys.CLOCK_LINE_PREFIX) })
    }

    @Test
    fun idsKeepToPlainLetters() {
        assertEquals("kuche_2_battery", Discovery.slug("Küche 2 – Battery"))
        assertEquals("", Discovery.slug("!?"))
    }

    @Test
    fun aPrefixIsOnePlainLevel() {
        for (good in listOf("", "hall2", "Kitchen_2-b")) assertTrue(good, Topics.isValidPrefix(good))
        for (bad in listOf("a/b", "+", "#", "a b", "ä", "homeassistant", "kiolauncher", "x".repeat(65))) assertFalse(bad, Topics.isValidPrefix(bad))
    }
}
