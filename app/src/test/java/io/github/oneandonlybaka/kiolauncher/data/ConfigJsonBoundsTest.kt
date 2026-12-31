// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigJsonBoundsTest {
    private val full = everythingChanged

    /** What is set at the tablet or on the setup page only, or is no setting at all. */
    private fun Config.local() = listOf(
        deviceId, mqttHost, mqttPort, mqttTls, allowPlain, signedOnly, signatureChecked, mqttUser, mqttTopic, remoteConfig, lockEnabled, photoFolder,
        sipEnabled, sipServer, sipUser, sipTransport, sipDoorNumber, doorCamera, doorCameraUser, sipDoorButtons, sipDoorName, sipDoorCall, moreDoors, sipTargets, sipAnswerLocked, sipRemoteCalls, intercomEnabled, lockRemoteUnlock,
        mqttCertPin, sipCert, haUrl,
    )

    private fun fields(json: String) = Json.parseToJsonElement(json) as JsonObject

    private val readable = setOf(
        "mode", "dashboard_url", "device_name", "background", "background_dim", "background_blur", "rest_display", "rest_dashboard_url", "clock_style",
        "clock_color", "forest_color", "photo_seconds", "photo_captions", "color_theme", "accent_color", "icon_pack", "idle_seconds", "clock_lines",
        "sip_targets", "sip_door_number", "sip_door_name", "sip_door_call", "sip_more_doors", "sip_door_buttons", "hidden_entities", "idle_dim_seconds", "screen_timeout_seconds", "idle_dim_brightness",
        "night_schedule", "night_start", "night_end", "night_brightness", "night_clock_style", "night_clock_color", "timer_tone", "timers_on_lock",
        "home_after_lock", "app_notifications", "pause_video_on_leave", "player_autostart", "assist_enabled", "ha_url", "assist_pipeline", "assist_device",
        "assist_wake_word", "assist_wake_word_model", "assist_when_locked", "assist_echo_cancel", "player_entity", "motion_enabled", "motion_sensitivity",
        "motion_wake", "auto_brightness", "auto_brightness_min", "auto_brightness_max", "proximity_wake", "clock_show_title", "weather_entity",
        "hide_status_bar", "show_battery", "tiles",
    )

    /** A setting that becomes readable has to be put on this list by somebody who has asked whether it may be. */
    @Test
    fun exactlyTheseSettingsAreReadable() {
        assertEquals(readable, fields(ConfigJson.encode(Config())).keys)
        assertEquals(readable, fields(ConfigJson.encode(full)).keys)
    }

    @Test
    fun nothingOfTheBrokerTheAccountsOrTheSwitchesOfTheTabletIsReadable() {
        val json = ConfigJson.encode(full)
        for (secret in listOf("sentinel", "1883", "tls", "AA:BB")) assertFalse(secret, json.contains(secret, ignoreCase = true))
        // Flipping every switch that is the tablet's own changes nothing of what is published.
        val flipped = full.copy(
            mqttTls = true, allowPlain = false, signedOnly = true, signatureChecked = false, remoteConfig = false, lockEnabled = false, sipEnabled = false,
            sipAnswerLocked = true, sipRemoteCalls = false, lockRemoteUnlock = false, mqttPort = 8883, photoFolder = "", mqttCertPin = "", sipCert = "",
        )
        assertEquals(json, ConfigJson.encode(flipped))
    }

    private val localNames = listOf(
        "device_id", "mqtt_host", "mqtt_port", "mqtt_tls", "allow_plain", "signed_only", "signature_checked", "signature_key", "mqtt_user", "mqtt_password",
        "mqtt_topic", "mqtt_cert_pin", "sip_cert", "remote_config", "lock_enabled", "lock_remote_unlock", "pattern", "pattern_hash", "pattern_recovery", "recovery_password",
        "ha_token", "token", "photo_folder", "sip_enabled", "sip_server", "sip_user", "sip_password", "sip_transport", "sip_answer_locked", "sip_remote_calls",
        "setup_enabled", "setup_identity", "ha_url_pinned",
    )

    @Test
    fun whatIsTheTabletsOwnHasNoNameFromOutside() {
        fun camel(name: String) = name.split('_').mapIndexed { index, part -> if (index == 0) part else part.replaceFirstChar(Char::uppercase) }.joinToString("")
        val names = localNames + localNames.map(::camel) + localNames.map { it.uppercase() } + localNames.map { " $it" } + localNames.map { "$it " }
        for (stored in listOf(Config(), full)) {
            for (value in listOf("true", "false", "1", "\"x\"", "\"content://media/x\"", "null", "[\"x\"]")) {
                val sent = names.joinToString(",", "{", "}") { "\"$it\":$value" }
                val result = ConfigJson.apply(stored, sent)
                assertEquals(stored, result.config)
                assertEquals(names.toSet().size, result.errors.size)
                assertTrue(result.errors.all { it.startsWith("unknown key ") })
            }
        }
    }

    @Test
    fun whatIsReadOnlyIsRefusedHoweverItIsSent() {
        val refused = { key: String -> "'$key' can only be set at the tablet or on its setup page" }
        for ((key, values) in mapOf(
            "ha_url" to listOf("\"\"", "\"https://evil.example\"", "\"https://ha.example:8123/\"", "\"https://HA.example:8123\"", "\"http://ha.example:8123\"", "null", "1", "[\"https://ha.example:8123\"]"),
            "sip_door_number" to listOf("\"\"", "\"**611\"", "\"**6100\"", "null", "610", "[\"**610\"]"),
            "sip_door_buttons" to listOf("[]", "[\"Front door=#2\"]", "[\"Front door=#1\",\"Back door=#2\"]", "\"Front door=#1\"", "null", "[null]", "[[\"Front door=#1\"]]"),
            "sip_door_name" to listOf("\"\"", "\"Garden\"", "null", "[\"Street\"]"),
            "sip_door_call" to listOf("\"\"", "\"0900123456\"", "null", "612"),
            "sip_more_doors" to listOf("[]", "null", "\"\"", "[{\"slot\":2,\"number\":\"0900123456\"}]", "[{\"slot\":3,\"camera\":\"rtsp://evil.example/\"}]"),
            "sip_targets" to listOf("[]", "[\"Office=0900123456\"]", "[\"Office=**611\",\"Other=1\"]", "\"Office=**611\"", "null", "[1]"),
        )) {
            for (value in values) {
                val result = ConfigJson.apply(full, """{"$key":$value}""")
                assertEquals("$key $value", full, result.config)
                assertEquals("$key $value", listOf(refused(key)), result.errors)
            }
        }
        // On a tablet that has none of them yet, too: the first one is not taken from outside either.
        val first = ConfigJson.apply(Config(), """{"ha_url":"https://evil.example","sip_door_number":"1","sip_door_buttons":["a=1"],"sip_targets":["a=1"]}""")
        assertEquals(Config(), first.config)
        assertEquals(4, first.errors.size)
    }

    /** A configuration read from a tablet can be sent to it again, whatever is stored there. */
    @Test
    fun whatWasReadCanBeSentBack() {
        for (stored in listOf(Config(), full, Config(deviceName = "x".repeat(100)), Config(nightStart = "6:30", accentColor = "#ff8800"))) {
            val result = ConfigJson.apply(stored, ConfigJson.encode(stored))
            assertEquals(emptyList<String>(), result.errors)
            assertEquals(stored.local(), result.config.local())
            assertEquals(ConfigJson.encode(result.config), ConfigJson.encode(ConfigJson.apply(result.config, ConfigJson.encode(result.config)).config))
        }
        assertEquals(full, ConfigJson.apply(full, ConfigJson.encode(full)).config)
        assertEquals(Config(), ConfigJson.apply(Config(), ConfigJson.encode(Config())).config)
    }

    @Test
    fun aNameIsOneLineOfAtMostSixtyFourCharactersAndNotEmptiedFromOutside() {
        assertEquals("Küche 2", ConfigJson.apply(full, """{"device_name":"  Küche 2 "}""").config.deviceName)
        assertEquals("x".repeat(64), ConfigJson.apply(full, """{"device_name":"${"x".repeat(64)}"}""").config.deviceName)
        for (name in listOf("", " ", "x".repeat(65), "a\\nb", "a\\u0000b", "a\\tb", "a\\u001bb", "a\\u007fb", "a\\u0085b")) {
            val result = ConfigJson.apply(full, """{"device_name":"$name"}""")
            assertEquals(name, full, result.config)
            assertEquals(name, listOf("invalid value for 'device_name'"), result.errors)
        }
    }

    private val hostile = listOf(
        "null", "true", "false", "0", "-1", "1", "3", "10", "1.0", "1.5", "1e2", "-0", "2147483647", "2147483648", "-2147483649", "99999999999999999999", "NaN", "TRUE",
        "\"\"", "\" \"", "\"x\"", "\"true\"", "\"1\"", "\"same\"", "\"local\"", "\"#000000\"", "\"a\\nb\"", "\"\\u0000\"", "\"${"x".repeat(5_000)}\"", "\"http://x.example\"",
        "\"content://media/x\"", "\"12:00\"", "[]", "[1]", "[null]", "[\"x\"]", "[\"\"]", "[\"a\",\"a\"]", "[[]]", "[\"a\\nb\"]", "{}", "{\"a\":1}",
        (1..300).joinToString(",", "[", "]") { "\"a$it\"" },
    )

    /** Whatever one key is sent with: it is taken or reported, the tablet's own settings stay, and what is stored then can be read and sent back. */
    @Test
    fun anyValueOfAnyKeyIsTakenOrReportedAndLeavesAStateThatHolds() {
        for (stored in listOf(Config(), full)) {
            for (key in readable + "nope") {
                for (value in hostile) {
                    val what = "$key=${value.take(40)}"
                    val result = ConfigJson.apply(stored, """{"$key":$value}""")
                    assertTrue(what, result.errors.size <= 1)
                    if (result.errors.isNotEmpty()) assertEquals(what, stored, result.config)
                    assertEquals(what, stored.local(), result.config.local())
                    val again = ConfigJson.apply(result.config, ConfigJson.encode(result.config))
                    assertEquals(what, emptyList<String>(), again.errors)
                    assertEquals(what, ConfigJson.encode(result.config), ConfigJson.encode(again.config))
                }
            }
        }
    }

    /** A template on a number helper in Home Assistant writes `120.0` for 120. */
    @Test
    fun aWholeNumberMayBeWrittenWithADecimalPoint() {
        for (written in listOf("120", "120.0", "120.000", "1.2e2", "1.20E+2", "12e1", "1200e-1", "0.12e3", "120e0", "120.0e-0")) {
            val result = ConfigJson.apply(Config(), """{"idle_seconds": $written, "idle_dim_seconds": $written, "screen_timeout_seconds": $written, "photo_seconds": $written}""")
            assertEquals(written, emptyList<String>(), result.errors)
            assertEquals(written, Config().copy(idleSeconds = 120, idleDimSeconds = 120, screenTimeoutSeconds = 120, photoSeconds = 120), result.config)
        }
        val small = ConfigJson.apply(Config(), """{"background_dim": 50.0, "background_blur": 2.5e1, "motion_sensitivity": 3.0, "night_brightness": 0.0, "idle_seconds": -0.0}""")
        assertEquals(emptyList<String>(), small.errors)
        assertEquals(Config().copy(backgroundDim = 50, backgroundBlur = 25, motionSensitivity = 3, nightBrightness = 0, idleSeconds = 0), small.config)
    }

    @Test
    fun whatIsNoWholeNumberInTheRangeStaysRefusedHoweverItIsWritten() {
        for (written in listOf(
            "120.5", "1.205e2", "0.5", "1e-1", "119.99999999999999999999", "120.0000000000000000000001", "120.00000000000000000000000000000000000000000000000000",
            "86401.0", "8.6401e4", "1e5", "1e999", "1e9999", "1e999999999999", "1e-999999999999", "-1.0", "-1e0", "-0.5", "4294967416.0", "4.294967416e9",
            "NaN", "Infinity", "-Infinity", "0x78", "0x1p4", "120d", "120f", "120L", "1_20", "+120", "+120.0", ".5", "120.", "1e", "e2", "1.2.0", "--120",
            "\"120.0\"", "\"1.2e2\"", "true", "null", "[120.0]", "{\"a\":120.0}",
        )) {
            val result = ConfigJson.apply(Config(), """{"idle_seconds": $written}""")
            assertEquals(written, Config(), result.config)
            assertTrue(written, result.errors.isNotEmpty())
        }
    }

    @Test
    fun numbersHaveTheirRangesAndAreWholeNumbers() {
        val ranges = mapOf(
            "background_dim" to 0..100, "background_blur" to 0..25, "photo_seconds" to 10..3600, "idle_seconds" to 0..86_400, "idle_dim_seconds" to 0..86_400,
            "idle_dim_brightness" to 0..100, "night_brightness" to 0..100, "motion_sensitivity" to 1..3, "auto_brightness_min" to 0..100,
            "auto_brightness_max" to 0..100, "screen_timeout_seconds" to 10..86_400,
        )
        for ((key, range) in ranges) {
            for (good in listOf(range.first, range.last)) {
                // The two ends of the brightness are judged together, so each starts from a range that leaves it room.
                val result = ConfigJson.apply(Config(autoBrightnessMin = 0, autoBrightnessMax = 100), """{"$key":$good}""")
                assertEquals("$key $good", emptyList<String>(), result.errors)
                assertEquals("$key $good", good.toString(), fields(ConfigJson.encode(result.config))[key].toString())
            }
            for (bad in listOf("${range.first - 1}", "${range.last + 1}", "-1", "${range.first}.5", "\"${range.first}\"", "\"${range.first}.0\"", "4294967306", "true", "[${range.first}]")) {
                if (key == "screen_timeout_seconds" && bad == "-1") continue
                assertEquals("$key $bad", listOf("invalid value for '$key'"), ConfigJson.apply(Config(), """{"$key":$bad}""").errors)
            }
        }
        // The display timeout has two more: never, and Android's own.
        assertEquals(0, ConfigJson.apply(full, """{"screen_timeout_seconds":0}""").config.screenTimeoutSeconds)
        assertEquals(null, ConfigJson.apply(full, """{"screen_timeout_seconds":null}""").config.screenTimeoutSeconds)
        assertEquals(listOf("invalid value for 'screen_timeout_seconds'"), ConfigJson.apply(full, """{"screen_timeout_seconds":-1}""").errors)
    }

    @Test
    fun switchesAreTrueOrFalseAndNothingLikeIt() {
        val switches = fields(ConfigJson.encode(Config())).filterValues { it.toString() == "true" || it.toString() == "false" }.keys
        assertEquals(18, switches.size)
        for (key in switches) {
            for (value in listOf(true, false)) {
                assertEquals(key, value.toString(), fields(ConfigJson.encode(ConfigJson.apply(full, """{"$key":$value}""").config))[key].toString())
            }
            for (bad in listOf("\"true\"", "1", "0", "\"ON\"", "null", "[true]", "\"\"")) {
                assertEquals("$key $bad", listOf("invalid value for '$key'"), ConfigJson.apply(full, """{"$key":$bad}""").errors)
            }
        }
    }

    @Test
    fun listsHaveTheirLengthsAndTheirEntriesTheirForm() {
        fun list(count: Int, entry: (Int) -> String) = (1..count).joinToString(",", "[", "]") { "\"${entry(it)}\"" }
        fun errors(json: String) = ConfigJson.apply(Config(), json).errors
        assertEquals(emptyList<String>(), errors("""{"tiles":${list(200) { "org.example.a$it" }}}"""))
        assertEquals(emptyList<String>(), errors("""{"tiles":["${"a".repeat(255)}"]}"""))
        assertEquals(listOf("org.example.a", "b"), ConfigJson.apply(Config(), """{"tiles":[" org.example.a ","b","org.example.a"]}""").config.tiles)
        for (bad in listOf("[\"${"a".repeat(256)}\"]", "[\"a b\"]", "[\"a\\nb\"]", "[\"a/b\"]", "[\"\"]", "[\"a\",null]", "[\"a\",1]", "[\"ä\"]", "\"a\"", "[\"a;b\"]", "[\"a,b\"]")) {
            assertEquals(bad, listOf("invalid value for 'tiles'"), errors("""{"tiles":$bad}"""))
        }
        assertEquals(emptyList<String>(), errors("""{"hidden_entities":${list(100) { "sensor_$it" }}}"""))
        for (bad in listOf(list(101) { "sensor_$it" }, "[\"Battery\"]", "[\"a b\"]", "[\"\"]", "[\"${"a".repeat(41)}\"]", "[null]", "[1]", "\"battery\"", "[\" battery\"]", "[\"a/b\"]", "[\"a#\"]")) {
            assertEquals(bad.take(30), listOf("invalid value for 'hidden_entities'"), errors("""{"hidden_entities":$bad}"""))
        }
        assertEquals(setOf("battery"), ConfigJson.apply(Config(), """{"hidden_entities":["battery","battery"]}""").config.hiddenEntities)
        assertEquals(listOf("a", "", "c"), ConfigJson.apply(Config(), """{"clock_lines":[" a ","","c"]}""").config.clockLines)
        assertEquals(emptyList<String>(), errors("""{"clock_lines":["${"ä".repeat(60)}"]}"""))
        for (bad in listOf("[\"a\",\"b\",\"c\",\"d\"]", "[\"${"a".repeat(61)}\"]", "[\"a\\nb\"]", "[null]", "[1]", "\"a\"", "[[\"a\"]]")) {
            assertEquals(bad, listOf("invalid value for 'clock_lines'"), errors("""{"clock_lines":$bad}"""))
        }
    }

    @Test
    fun textsHaveTheirForm() {
        fun errors(json: String) = ConfigJson.apply(Config(), json).errors
        assertEquals("#AB12EF", ConfigJson.apply(Config(), """{"accent_color":" #ab12ef "}""").config.accentColor)
        assertEquals("", ConfigJson.apply(full, """{"accent_color":""}""").config.accentColor)
        for (bad in listOf("ab12ef", "#ab12e", "#ab12eff", "#ab12eg", "red", "#ab 12ef")) assertEquals(bad, 1, errors("""{"accent_color":"$bad"}""").size)
        assertEquals("06:05", ConfigJson.apply(Config(), """{"night_start":"6:05"}""").config.nightStart)
        for (bad in listOf("24:00", "12:60", "12", "12:5", "-1:00", "12:00:00", "noon", "")) assertEquals(bad, 1, errors("""{"night_end":"$bad"}""").size)
        assertEquals("", ConfigJson.apply(full, """{"icon_pack":""}""").config.iconPack)
        for (bad in listOf("a b", "a/b", "ä", "a".repeat(256))) assertEquals(bad, 1, errors("""{"icon_pack":"$bad"}""").size)
        assertEquals("a".repeat(64), ConfigJson.apply(Config(), """{"assist_pipeline":"${"a".repeat(64)}"}""").config.assistPipeline)
        assertEquals(1, errors("""{"assist_pipeline":"${"a".repeat(65)}"}""").size)
        assertEquals("0a1b", ConfigJson.apply(Config(), """{"assist_device":"0a1b"}""").config.assistDevice)
        assertEquals("", ConfigJson.apply(Config(assistDevice = "0a1b"), """{"assist_device":""}""").config.assistDevice)
        for (wrong in listOf("\"${"a".repeat(65)}\"", "\"a b\"", "\"a/b\"", "7", "null")) assertEquals(wrong, 1, errors("""{"assist_device":$wrong}""").size)
        for (bad in listOf("media_player.A", "light.a", "media_player.", "media_player.a b", "media_player." + "a".repeat(81))) assertEquals(bad, 1, errors("""{"player_entity":"$bad"}""").size)
        for (bad in listOf("weather.A", "sensor.a", "weather.", "weather.a'")) assertEquals(bad, 1, errors("""{"weather_entity":"$bad"}""").size)
        for (key in listOf("night_clock_style", "night_clock_color")) {
            assertEquals(emptyList<String>(), errors("""{"$key":"same"}"""))
            for (bad in listOf("SAME", "", "null")) assertEquals("$key $bad", 1, errors("""{"$key":"$bad"}""").size)
            assertEquals(1, errors("""{"$key":null}""").size)
        }
        for (key in listOf("mode", "rest_display", "clock_style", "clock_color", "forest_color", "color_theme", "assist_wake_word_model")) {
            for (bad in listOf("", " ", "x", "Wall", "DESK", "clock ", "same")) assertEquals("$key $bad", 1, errors("""{"$key":"$bad"}""").size)
        }
    }

    @Test
    fun whatIsNoObjectChangesNothing() {
        for (payload in listOf(
            "", " ", "null", "true", "1", "\"mode\"", "[]", "[{\"mode\":\"wall\"}]", "{", "{\"mode\":\"wall\"", "{\"mode\":\"wall\"}}", "{\"mode\":\"wall\"}{\"mode\":\"wall\"}",
            "{mode:wall}", "{'mode':'wall'}", "{\"mode\":\"wall\",}", "\uFEFF{\"mode\":\"wall\"}", "[".repeat(60_000), "{\"a\":".repeat(20_000) + "1" + "}".repeat(20_000) + "x",
        )) {
            val result = ConfigJson.apply(full, payload)
            assertEquals(payload.take(40), full, result.config)
            assertEquals(payload.take(40), listOf("payload is not a JSON object"), result.errors)
        }
        assertEquals(full, ConfigJson.apply(full, "{}").config)
        assertEquals(emptyList<String>(), ConfigJson.apply(full, " {\n} ").errors)
        // Twenty thousand objects inside each other are either read or given up on; neither ends the launcher.
        val deep = ConfigJson.apply(full, "{\"a\":" + "{\"a\":".repeat(20_000) + "1" + "}".repeat(20_001))
        assertEquals(full, deep.config)
        assertEquals(1, deep.errors.size)
    }

    @Test
    fun aKeySentTwiceCountsOnceAndEveryKeyIsJudgedByItself() {
        assertEquals(Mode.Desk, ConfigJson.apply(full, """{"mode":"wall","mode":"desk"}""").config.mode)
        val mixed = ConfigJson.apply(Config(), """{"mode":"wall","mode":7,"idle_seconds":60,"nope":1,"":2,"idle_dim_seconds":-5}""")
        assertEquals(Config(idleSeconds = 60), mixed.config)
        assertEquals(listOf("invalid value for 'mode'", "unknown key 'nope'", "unknown key ''", "invalid value for 'idle_dim_seconds'"), mixed.errors)
    }

    @Test
    fun aKeyIsReportedAsItCameEvenIfItIsLongOrOdd() {
        val result = ConfigJson.apply(full, "{\"mode\\u0000'\\n\":1}")
        assertEquals(full, result.config)
        assertEquals(listOf("unknown key 'mode\u0000'\n'"), result.errors)
    }

    @Test
    fun streamingTheRoomIsNotChosenFromOutsideEvenByAnotherSpelling() {
        val stored = Config(assistWakeWordModel = WakeWord.HeyJarvis)
        for (value in listOf("home_assistant", "HOME_ASSISTANT", " home_assistant", "home assistant", "HomeAssistant")) {
            val result = ConfigJson.apply(stored, """{"assist_wake_word_model":"$value"}""")
            assertEquals(value, stored, result.config)
            assertEquals(value, 1, result.errors.size)
        }
        // What is stored may come back, and a word of the tablet's own may take its place; then the way back is closed.
        val streaming = Config(assistWakeWordModel = WakeWord.HomeAssistant)
        assertEquals(emptyList<String>(), ConfigJson.apply(streaming, """{"assist_wake_word_model":"home_assistant"}""").errors)
        val left = ConfigJson.apply(streaming, """{"assist_wake_word_model":"okay_nabu"}""").config
        assertEquals(left, ConfigJson.apply(left, """{"assist_wake_word_model":"home_assistant"}""").config)
    }
}
