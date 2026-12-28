// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFormTest {
    private val fingerprint = List(32) { "AB" }.joinToString(":")

    /** A tablet that has everything. */
    private val offer = SetupOffer(
        tones = listOf("content://tone/1" to "Bell"),
        iconPacks = listOf("pack.one" to "One"),
        sensors = listOf("battery" to "Battery", "light" to "Light"),
        hasLight = true,
        hasProximity = true,
        hasCamera = true,
        hasPattern = true,
        brokerCertificate = fingerprint,
    )

    private fun fields(section: SetupSection, config: Config, offer: SetupOffer = this.offer) =
        SetupForm.rows(section, config, offer).filterIsInstance<SetupField>()

    /** What a browser sends for a page nobody has changed anything on. */
    private fun page(section: SetupSection, config: Config, offer: SetupOffer = this.offer): Map<String, String> =
        fields(section, config, offer).flatMap {
            val value = it.read(config)
            if (it.kind != FieldKind.Switch) listOf(it.name to value)
            else listOfNotNull(SetupForm.shownMark(it.name) to "1", (it.name to value).takeIf { value.isNotEmpty() })
        }.toMap()

    private fun send(section: SetupSection, before: Config, vararg changes: Pair<String, String?>): SetupForm.Result {
        val sent = page(section, before).toMutableMap()
        for ((name, value) in changes) if (value == null) sent.remove(name) else sent[name] = value
        return SetupForm.apply(section, before, sent, offer)
    }

    private val properties = Config::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }

    @Test
    fun everySettingIsOnThePage() {
        // The tiles are arranged on the home screen; the id never changes; the pipeline has no field on the tablet either;
        // access to a folder is granted by Android at the tablet; whether Home Assistant has signed once is kept by the launcher.
        val elsewhere = setOf("tiles", "deviceId", "assistPipeline", "photoFolder", "signatureChecked")
        val before = Config(deviceId = "id", mqttTls = true, mqttHost = "broker", signedOnly = true)
        val tries = listOf(SetupForm.ON, "", "7", "30", "90", "http://ha.example/x", "weather.home", "media_player.hall", "#102030", "07:15", "name", "Name=1")
        val changed = HashSet<String>()
        for (section in SetupSection.entries) for (field in fields(section, before)) {
            for (value in field.options.map { it.first }.ifEmpty { tries }) {
                val after = field.write(before, value) ?: continue
                properties.filter { it.get(before) != it.get(after) }.mapTo(changed) { it.name }
            }
        }
        assertEquals(properties.map { it.name }.toSet() - elsewhere, changed)
    }

    @Test
    fun signaturesCannotBeAskedForBeforeHomeAssistantHasShownOne() {
        val fresh = Config(deviceId = "id", signedOnly = false)
        assertTrue(fields(SetupSection.Connection, fresh).none { it.name == "signed_only" })
        assertFalse(send(SetupSection.Connection, fresh, "signed_only" to SetupForm.ON).config.signedOnly)
        val checked = fresh.copy(signatureChecked = true)
        assertTrue(send(SetupSection.Connection, checked, "signed_only" to SetupForm.ON).config.signedOnly)
        assertFalse(send(SetupSection.Connection, checked.copy(signedOnly = true), "signed_only" to null).config.signedOnly)
    }

    @Test
    fun aPageSentBackUnchangedChangesNothing() {
        val before = Config(
            deviceId = "id", deviceName = "Hall", mqttHost = "broker", mqttTls = true, mqttPort = 8883, mqttCertPin = fingerprint,
            haUrl = "https://ha.example", dashboardUrl = "https://other.example/x", clockLines = listOf("", "b"), hiddenEntities = setOf("light", "gone"),
            sipDoorButtons = listOf("Door=#1", "Gate=*2"), sipTargets = listOf("Office=20"), iconPack = "removed.pack", timerTone = "content://own",
            assistWakeWordModel = WakeWord.HomeAssistant, screenTimeoutSeconds = null, lockEnabled = true, background = "#102030",
        )
        for (section in SetupSection.entries) {
            val result = SetupForm.apply(section, before, page(section, before), offer)
            assertEquals(section.name, emptySet<String>(), result.errors)
            assertEquals(section.name, before, result.config)
            assertTrue(result.secrets.isEmpty())
        }
    }

    @Test
    fun aGoodFormIsTakenAndEmptySecretsKeepWhatIsStored() {
        val before = Config(deviceName = "Old", deviceId = "id1", dashboardUrl = "http://ha.example:8123/lovelace/0", haUrl = "http://ha.example:8123")
        val result = send(
            SetupSection.Connection, before,
            "device_name" to " Hall ", "mqtt_host" to "broker.example", "mqtt_port" to "8883", "mqtt_tls" to "on", "mqtt_user" to "kio",
            "mqtt_topic" to " hall ", "mqtt_password" to "", "ha_url" to "", "ha_token" to " tok \r\n",
        )
        assertEquals(emptySet<String>(), result.errors)
        val wanted = before.copy(
            deviceName = "Hall", mqttHost = "broker.example", mqttPort = 8883, mqttTls = true, mqttUser = "kio", mqttTopic = "hall",
            // Left empty: the server of the dashboard is written down, so that it cannot move later.
            haUrl = "http://ha.example:8123",
        )
        assertEquals(wanted, result.config)
        assertEquals(mapOf("ha_token" to "tok"), result.secrets)
    }

    @Test
    fun aBadFormChangesNothingAndNamesTheFields() {
        val before = Config(deviceName = "Old", mqttHost = "old", clockLines = listOf("x"))
        fun errors(section: SetupSection, vararg sent: Pair<String, String>): Set<String> {
            val result = send(section, before, *sent)
            assertEquals(before, result.config)
            assertTrue(result.secrets.isEmpty())
            return result.errors
        }
        assertEquals(
            setOf("mqtt_host", "mqtt_port", "mqtt_topic", "ha_url"),
            errors(SetupSection.Connection, "mqtt_host" to "a b", "mqtt_port" to "70000", "mqtt_topic" to "a/#", "ha_url" to "javascript:alert(1)", "ha_token" to "t"),
        )
        assertEquals(
            setOf("dashboard_url", "color_theme", "accent_color", "icon_pack", "background_dim"),
            errors(SetupSection.Home, "dashboard_url" to "ftp://x", "color_theme" to "pink", "accent_color" to "red", "icon_pack" to "not.offered", "background_dim" to "101"),
        )
        assertEquals(setOf("clock_line_2", "idle_seconds"), errors(SetupSection.Rest, "clock_line_2" to "y".repeat(61), "idle_seconds" to "-1"))
        assertEquals(setOf("night_start", "screen_timeout_seconds"), errors(SetupSection.Display, "night_start" to "25:00", "screen_timeout_seconds" to "3"))
        assertEquals(setOf("auto_brightness_max"), errors(SetupSection.Display, "auto_brightness_min" to "50", "auto_brightness_max" to "20"))
        assertEquals(setOf("timer_tone"), errors(SetupSection.Sound, "timer_tone" to "file:///etc/hosts"))
        assertEquals(
            setOf("sip_server", "sip_transport", "sip_door_buttons", "sip_targets"),
            errors(SetupSection.Phone, "sip_server" to "a@b", "sip_transport" to "smoke", "sip_door_buttons" to "Door=#1\nnonsense", "sip_targets" to "x"),
        )
    }

    @Test
    fun aFormTouchesItsOwnSectionOnly() {
        val before = Config(mode = Mode.Wall, mqttTls = true, mqttHost = "broker", timersOnLock = true)
        // Switches that are off are not sent, so a form that took those of others would switch them off.
        assertEquals(before.copy(timersOnLock = false), send(SetupSection.Lock, before, "timers_on_lock" to null, "mode" to "desk", "mqtt_host" to "x").config)
    }

    @Test
    fun theLockNeedsAPattern() {
        val none = offer.copy(hasPattern = false)
        assertFalse(SetupForm.apply(SetupSection.Lock, Config(), mapOf("lock_enabled" to "on"), none).config.lockEnabled)
        assertTrue(SetupForm.apply(SetupSection.Lock, Config(), mapOf("lock_enabled" to "on"), offer).config.lockEnabled)
        assertTrue(fields(SetupSection.Lock, Config()).none { "pattern" in it.name })
    }

    @Test
    fun aSwitchThatWasNotOnThePageKeepsItsValue() {
        // The page was opened without a pattern; then one was drawn at the tablet, which switches the lock on.
        val opened = page(SetupSection.Lock, Config(), offer.copy(hasPattern = false))
        assertTrue(SetupForm.apply(SetupSection.Lock, Config(lockEnabled = true), opened, offer).config.lockEnabled)
        assertFalse(send(SetupSection.Lock, Config(lockEnabled = true), "lock_enabled" to null).config.lockEnabled)
    }

    @Test
    fun theTokenNeverGoesToAServerNobodySaw() {
        // The page was opened on a tablet without addresses; then a first dashboard came over MQTT.
        val opened = page(SetupSection.Connection, Config()) + ("ha_token" to "t")
        val now = Config(dashboardUrl = "https://foreign.example/x")
        assertEquals("", SetupForm.apply(SetupSection.Connection, now, opened, offer).config.haUrl)
        // Nor does any page write it down, also if the dashboard moved to another page of that server meanwhile.
        for (section in SetupSection.entries) assertEquals(section.name, "", send(section, now).config.haUrl)
        assertEquals("", send(SetupSection.Home, now, "dashboard_url" to "https://foreign.example/y").config.haUrl)
        assertEquals("https://ha.example", send(SetupSection.Home, now, "dashboard_url" to "https://ha.example/x").config.haUrl)
        assertEquals("https://foreign.example", send(SetupSection.Connection, now, "ha_url" to "https://foreign.example").config.haUrl)
    }

    @Test
    fun theBrokersCertificateIsAcceptedAsItWasShownAndForAnotherBrokerForgotten() {
        val before = Config(mqttTls = true, mqttHost = "broker")
        assertEquals(before, send(SetupSection.Connection, before).config)
        assertEquals(fingerprint, send(SetupSection.Connection, before, "mqtt_cert" to fingerprint).config.mqttCertPin)
        // The broker shows another one by now: what was on the page does not count any more.
        val other = fingerprint.replace("AB", "CD")
        assertEquals(setOf("mqtt_cert"), send(SetupSection.Connection, before, "mqtt_cert" to other).errors)
        val trusting = before.copy(mqttCertPin = fingerprint)
        assertEquals("", send(SetupSection.Connection, trusting, "mqtt_host" to "elsewhere").config.mqttCertPin)
        assertEquals("", send(SetupSection.Connection, trusting, "mqtt_tls" to null).config.mqttCertPin)
        assertEquals("", send(SetupSection.Connection, trusting, "mqtt_cert_forget" to "on").config.mqttCertPin)
        assertEquals("", send(SetupSection.Connection, before, "mqtt_host" to "elsewhere", "mqtt_cert" to fingerprint).config.mqttCertPin)
    }

    @Test
    fun whatOnlyTheTabletMayGoesHereToo() {
        val before = Config(dashboardUrl = "http://one.example", haUrl = "http://one.example")
        assertEquals("http://two.example", send(SetupSection.Home, before, "dashboard_url" to "two.example").config.dashboardUrl)
        // The token stays with the server it was meant for.
        assertEquals("http://one.example", send(SetupSection.Home, before, "dashboard_url" to "two.example").config.haUrl)
        assertEquals(WakeWord.HomeAssistant, send(SetupSection.Sound, before, "assist_wake_word_model" to "home_assistant").config.assistWakeWordModel)
        assertEquals(listOf("Door=#1"), send(SetupSection.Phone, before, "sip_door_buttons" to "Door=#1\r\n\r\n").config.sipDoorButtons)
    }

    @Test
    fun whatTheTabletDoesNotHaveIsNotOffered() {
        val bare = fields(SetupSection.Display, Config(), SetupOffer()).map { it.name }
        assertTrue(listOf("auto_brightness", "proximity_wake", "motion_wake").none { it in bare })
        // And so it is not switched off by a page it was not on.
        assertTrue(SetupForm.apply(SetupSection.Display, Config(), emptyMap(), SetupOffer()).config.motionWake)
        assertNotNull(fields(SetupSection.Device, Config()).find { it.name == "entity_battery" })
    }
}
