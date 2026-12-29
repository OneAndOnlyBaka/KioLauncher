// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigJsonTest {
    private val base = Config(
        tiles = listOf("a.b"), mode = Mode.Desk, dashboardUrl = "http://ha:8123",
        deviceId = "ab12cd34", deviceName = "Desk", mqttHost = "broker", mqttUser = "secret-user", mqttTopic = "secret-topic",
    )

    @Test
    fun motionSettings() {
        val result = ConfigJson.apply(base, """{"motion_enabled":true,"motion_sensitivity":3,"motion_wake":false}""")
        assertTrue(result.errors.isEmpty())
        assertTrue(result.config.motionEnabled)
        assertEquals(3, result.config.motionSensitivity)
        assertFalse(result.config.motionWake)
        assertEquals(listOf("invalid value for 'motion_sensitivity'"), ConfigJson.apply(base, """{"motion_sensitivity":4}""").errors)
    }

    @Test
    fun wakeWords() {
        assertEquals(WakeWord.OkayNabu, base.assistWakeWordModel)
        val changed = ConfigJson.apply(base, """{"assist_wake_word_model":"hey_jarvis"}""").config
        assertEquals(WakeWord.HeyJarvis, changed.assistWakeWordModel)
        assertEquals(changed, ConfigJson.apply(base, ConfigJson.encode(changed)).config)
        assertEquals(
            listOf("invalid value for 'assist_wake_word_model'"),
            ConfigJson.apply(base, """{"assist_wake_word_model":"../other"}""").errors,
        )
    }

    @Test
    fun streamingTheMicrophoneIsChosenAtTheTablet() {
        val refused = ConfigJson.apply(base, """{"assist_wake_word_model":"home_assistant"}""")
        assertEquals(listOf("invalid value for 'assist_wake_word_model'"), refused.errors)
        assertEquals(base, refused.config)
        val streaming = base.copy(assistWakeWordModel = WakeWord.HomeAssistant)
        assertEquals(streaming, ConfigJson.apply(streaming, ConfigJson.encode(streaming)).config)
    }

    @Test
    fun startPageWhenLocking() {
        assertFalse(base.homeAfterLock)
        assertTrue(ConfigJson.apply(base, """{"home_after_lock":true}""").config.homeAfterLock)
        assertEquals(listOf("invalid value for 'home_after_lock'"), ConfigJson.apply(base, """{"home_after_lock":"later"}""").errors)
        val on = base.copy(homeAfterLock = true)
        assertEquals(on, ConfigJson.apply(base, ConfigJson.encode(on)).config)
    }

    @Test
    fun photosAndTheirFolder() {
        val changed = ConfigJson.apply(base, """{"clock_style":"photos","photo_seconds":120}""").config
        assertEquals(ClockStyle.Photos to 120, changed.clockStyle to changed.photoSeconds)
        assertEquals(false, ConfigJson.apply(base, """{"photo_captions":false}""").config.photoCaptions)
        assertEquals(listOf("invalid value for 'photo_captions'"), ConfigJson.apply(base, """{"photo_captions":"maybe"}""").errors)
        assertEquals(changed, ConfigJson.apply(base, ConfigJson.encode(changed)).config)
        for (wrong in listOf("9", "3601", "\"long\"", "null")) {
            assertEquals(listOf("invalid value for 'photo_seconds'"), ConfigJson.apply(base, """{"photo_seconds":$wrong}""").errors)
        }
        // The folder is a matter of the tablet alone: neither told nor taken.
        val own = base.copy(photoFolder = "content://own/tree")
        assertFalse(ConfigJson.encode(own).contains("content://own"))
        assertEquals(own, ConfigJson.apply(own, """{"photo_folder":"content://other/tree"}""").config)
    }

    @Test
    fun pausingVideos() {
        assertTrue(base.pauseVideoOnLeave)
        val off = ConfigJson.apply(base, """{"pause_video_on_leave":false}""").config
        assertFalse(off.pauseVideoOnLeave)
        assertEquals(off, ConfigJson.apply(base, ConfigJson.encode(off)).config)
    }

    @Test
    fun encodeLeavesOutBrokerAndId() {
        val json = ConfigJson.encode(base)
        assertTrue(json.contains("\"mode\":\"desk\""))
        assertTrue(json.contains("\"tiles\":[\"a.b\"]"))
        assertFalse(json.contains("secret-user"))
        assertFalse(json.contains("secret-topic"))
        assertFalse(json.contains("broker"))
        assertFalse(json.contains("ab12cd34"))
    }

    @Test
    fun roundTrip() {
        val changed = base.copy(mode = Mode.Wall, background = "#102030", backgroundDim = 10, tiles = listOf("x.y", "z"))
        assertEquals(changed, ConfigJson.apply(base, ConfigJson.encode(changed)).config)
    }

    @Test
    fun addressOfHomeAssistantIsNotTakenFromOutside() {
        val stored = base.copy(haUrl = "http://ha.example:8123")
        val moved = ConfigJson.apply(stored, """{"ha_url":"http://elsewhere.example:8123","mode":"wall"}""")
        assertEquals(stored.copy(mode = Mode.Wall), moved.config)
        assertEquals(listOf("'ha_url' can only be set at the tablet or on its setup page"), moved.errors)
        // The same address as stored is no change and no error.
        assertTrue(ConfigJson.apply(stored, """{"ha_url":"http://ha.example:8123"}""").errors.isEmpty())
    }

    @Test
    fun partialUpdateKeepsTheRest() {
        val result = ConfigJson.apply(base, """{"mode":"wall"}""")
        assertEquals(base.copy(mode = Mode.Wall), result.config)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun validPartsAreAppliedInvalidOnesReported() {
        val result = ConfigJson.apply(
            base,
            """{"mode":"wall","background_dim":500,"nope":1,"tiles":["ok.app","bad app"],"dashboard_url":"ftp://x"}""",
        )
        assertEquals(base.copy(mode = Mode.Wall), result.config)
        assertEquals(
            setOf(
                "invalid value for 'background_dim'", "unknown key 'nope'",
                "invalid value for 'tiles'", "invalid value for 'dashboard_url'",
            ),
            result.errors.toSet(),
        )
    }

    @Test
    fun secretsAndBrokerCannotBeSet() {
        val result = ConfigJson.apply(base, """{"mqtt_host":"evil","mqtt_password":"x","mqtt_topic":"y","device_id":"zzzzzzzz"}""")
        assertEquals(base, result.config)
        assertEquals(4, result.errors.size)
    }

    @Test
    fun wrongTypesAndGarbage() {
        assertEquals(listOf("payload is not a JSON object"), ConfigJson.apply(base, "not json").errors)
        assertEquals(listOf("payload is not a JSON object"), ConfigJson.apply(base, "[1]").errors)
        assertEquals(base, ConfigJson.apply(base, """{"mode":1,"background_dim":"40","background_blur":true}""").config)
    }

    @Test
    fun backgroundForms() {
        assertEquals(BackgroundSpec.Default, BackgroundSpec.parse(" "))
        assertEquals(BackgroundSpec.Solid(0x102030), BackgroundSpec.parse("#102030"))
        assertEquals(BackgroundSpec.Local, BackgroundSpec.parse("local"))
        assertEquals(BackgroundSpec.Remote("https://ha.local/local/wall.jpg"), BackgroundSpec.parse("https://ha.local/local/wall.jpg"))
        assertNull(BackgroundSpec.parse("#12"))
        assertNull(BackgroundSpec.parse("file:///sdcard/x.png"))
        assertNull(BackgroundSpec.parse("wall.jpg"))
    }

    @Test
    fun lookIsSettable() {
        val result = ConfigJson.apply(Config(), """{"color_theme":"forest","accent_color":"#ff8800","icon_pack":"com.donnnno.arcticons"}""")
        assertEquals(emptyList<String>(), result.errors)
        assertEquals(ColorTheme.Forest, result.config.colorTheme)
        assertEquals("#FF8800", result.config.accentColor)
        assertEquals("com.donnnno.arcticons", result.config.iconPack)
        assertEquals(1, ConfigJson.apply(Config(), """{"color_theme":"pink"}""").errors.size)
        assertEquals(1, ConfigJson.apply(Config(), """{"accent_color":"red"}""").errors.size)
    }

    @Test
    fun theTokenDoesNotFollowADashboardAddressFromOutside() {
        // Stored as the tablet or the setup page writes it: an empty address becomes the dashboard's server.
        val stored = Config(dashboardUrl = "http://ha.example:8123/lovelace/0").let {
            it.copy(haUrl = DashboardUrl.homeAssistant("", it.dashboardUrl, Config()))
        }
        assertEquals("http://ha.example:8123", stored.haUrl)
        // Another server is refused over MQTT anyway; and if the dashboard were elsewhere, as it
        // can be set at the tablet, the token's address still would not move.
        assertEquals(stored, ConfigJson.apply(stored, """{"dashboard_url":"http://elsewhere.example:8123/x"}""").config)
        assertEquals("http://ha.example:8123", stored.copy(dashboardUrl = "http://elsewhere.example:8123/x").haUrl)
        assertEquals("", DashboardUrl.homeAssistant("", "", Config()))
        assertEquals("https://own.example", DashboardUrl.homeAssistant("https://own.example", "http://ha.example:8123/x", Config()))
    }

    @Test
    fun theDoorIntercomAndTheConsentForCallsAreNotTakenFromOutside() {
        val stored = Config(sipDoorNumber = "20", sipDoorButtons = listOf("Front door=#1"))
        val result = ConfigJson.apply(
            stored,
            """{"sip_door_number":"0900123456","sip_door_buttons":["Front door=#9"],"sip_remote_calls":true}""",
        )
        assertEquals(stored, result.config)
        assertEquals(
            listOf(
                "'sip_door_number' can only be set at the tablet or on its setup page",
                "'sip_door_buttons' can only be set at the tablet or on its setup page",
                "unknown key 'sip_remote_calls'",
            ),
            result.errors,
        )
        assertTrue("sip_remote_calls" !in ConfigJson.encode(stored.copy(sipRemoteCalls = true)))
        // What is stored may come back unchanged, as when a whole configuration is published again.
        assertTrue(ConfigJson.apply(stored, """{"sip_door_number":"20","sip_door_buttons":["Front door=#1"]}""").errors.isEmpty())
    }

    @Test
    fun whomThePanelOffersToCallIsNotTakenFromOutside() {
        val stored = Config(sipTargets = listOf("Office=**611"))
        // Emptied first and set then, in one message: both are refused, in the order they come.
        val result = ConfigJson.apply(stored, """{"sip_targets":[],"sip_targets ":["Office=0900123456"]}""")
        assertEquals(stored, result.config)
        assertEquals("'sip_targets' can only be set at the tablet or on its setup page", result.errors.first())
        assertEquals(stored, ConfigJson.apply(stored, """{"sip_targets":["Office=0900123456"]}""").config)
        assertTrue("Office=**611" in ConfigJson.encode(stored))
        assertTrue(ConfigJson.apply(stored, """{"sip_targets":["Office=**611"]}""").errors.isEmpty())
    }

    @Test
    fun theTimerSoundIsOneOfTheTabletsOwn() {
        val stored = Config(timerTone = "content://com.example.files/7")
        for (tone in listOf("http://example.org/a.mp3", "file:///sdcard/a.mp3", "content://com.example.other/1")) {
            val result = ConfigJson.apply(stored, """{"timer_tone":"$tone"}""")
            assertEquals(stored, result.config)
            assertEquals(listOf("invalid value for 'timer_tone'"), result.errors)
        }
        assertEquals("content://media/internal/audio/media/3", ConfigJson.apply(stored, """{"timer_tone":"content://media/internal/audio/media/3"}""").config.timerTone)
        assertEquals("", ConfigJson.apply(stored, """{"timer_tone":""}""").config.timerTone)
        assertTrue(ConfigJson.apply(stored, """{"timer_tone":"content://com.example.files/7"}""").errors.isEmpty())
        // Emptied first and set then: the file that was stored is gone and does not come back from outside.
        assertEquals("", ConfigJson.apply(stored, """{"timer_tone":"","timer_tone ":"x"}""").config.timerTone)
    }

    @Test
    fun theTilesHaveALimit() {
        val many = (1..201).joinToString(",") { "\"a.b$it\"" }
        assertEquals(listOf("invalid value for 'tiles'"), ConfigJson.apply(Config(), """{"tiles":[$many]}""").errors)
    }

    @Test
    fun theDarkestBrightnessStaysBelowTheBrightest() {
        val stored = Config(autoBrightnessMin = 10, autoBrightnessMax = 50)
        val above = ConfigJson.apply(stored, """{"auto_brightness_min": 60}""")
        assertEquals(stored, above.config)
        assertEquals(listOf("'auto_brightness_min' must not be above 'auto_brightness_max'"), above.errors)
        assertEquals(stored, ConfigJson.apply(stored, """{"auto_brightness_max": 5}""").config)

        // Both ends in one message, in either order, and the rest of the message still counts.
        val moved = ConfigJson.apply(stored, """{"auto_brightness_min": 60, "auto_brightness_max": 90, "idle_seconds": 120}""")
        assertEquals(60 to 90, moved.config.autoBrightnessMin to moved.config.autoBrightnessMax)
        assertEquals(120, moved.config.idleSeconds)
        assertTrue(moved.errors.isEmpty())
        val down = ConfigJson.apply(Config(autoBrightnessMin = 60, autoBrightnessMax = 90), """{"auto_brightness_max": 40, "auto_brightness_min": 5}""")
        assertEquals(5 to 40, down.config.autoBrightnessMin to down.config.autoBrightnessMax)
        val kept = ConfigJson.apply(stored, """{"auto_brightness_min": 60, "idle_seconds": 120}""")
        assertEquals(120, kept.config.idleSeconds)
        assertEquals(10, kept.config.autoBrightnessMin)

        // What is stored the wrong way round can be read and sent back.
        val turned = Config(autoBrightnessMin = 80, autoBrightnessMax = 20)
        val again = ConfigJson.apply(turned, ConfigJson.encode(turned))
        assertEquals(turned, again.config)
        assertTrue(again.errors.isEmpty())
    }
}
