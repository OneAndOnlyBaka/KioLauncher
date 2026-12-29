// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class BackupTest {
    /** Every setting differs from its default, so that one that is forgotten shows. */
    private val full = Config(
        tiles = listOf("a.b"), mode = Mode.Wall, dashboardUrl = "https://ha.example/lovelace", deviceId = "ab12cd34",
        deviceName = "Kitchen", mqttHost = "broker.example", mqttPort = 8884, mqttTls = false, allowPlain = true, signedOnly = false, signatureChecked = true, mqttUser = "kio", mqttTopic = "kitchen",
        background = "#102030", backgroundDim = 10, backgroundBlur = 5, remoteConfig = true, lockEnabled = true,
        restDisplay = RestDisplay.Dashboard, restDashboardUrl = "https://ha.example/rest", clockStyle = ClockStyle.Forest,
        clockColor = ClockColor.Amber, forestColor = ClockColor.Blue, photoFolder = "content://photos", photoSeconds = 90, photoCaptions = false, colorTheme = ColorTheme.Rose, accentColor = "#AABBCC",
        iconPack = "icons.pack", idleSeconds = 60, clockLines = listOf("one"), hiddenEntities = setOf("battery"), idleDimSeconds = 30,
        idleDimBrightness = 7, screenTimeoutSeconds = 90, nightSchedule = true, nightStart = "21:00", nightEnd = "07:00",
        nightBrightness = 9, nightClockStyle = null, nightClockColor = null, timerTone = "content://1", timersOnLock = false,
        homeAfterLock = true, appNotifications = false, pauseVideoOnLeave = false, playerAutostart = true, assistEnabled = true,
        sipEnabled = true, sipServer = "pbx.example", sipUser = "12", sipTransport = "tls", sipDoorNumber = "30",
        sipDoorButtons = listOf("Door=#1"), sipTargets = listOf("Office=**611"), sipAnswerLocked = false, sipRemoteCalls = true,
        lockRemoteUnlock = true, mqttCertPin = "AA:BB", haUrl = "https://ha.example", assistPipeline = "p1", assistWakeWord = true,
        assistWakeWordModel = WakeWord.entries.last { it.onDevice && it != Config().assistWakeWordModel }, assistWhenLocked = true, assistEchoCancel = true,
        playerEntity = "media_player.kitchen", motionEnabled = true, motionSensitivity = 3, motionWake = false, autoBrightness = true,
        autoBrightnessMin = 6, autoBrightnessMax = 90, proximityWake = true, clockShowTitle = true, weatherEntity = "weather.home",
        hideStatusBar = false, showBattery = true,
    )
    private val alarms = listOf(Alarm("work", hour = 6, minute = 30, insist = true), Alarm("late", hour = 9, minute = 0))
    private fun content(config: Config = full) = Backup.parse(Backup.encode(config, alarms))!!

    private fun values(config: Config): Map<String, Any?> = Config::class.java.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) }
        .associate { field -> field.isAccessible = true; field.name to field.get(config) }

    @Test
    fun everySettingComesBackButTheOnesLeftOut() {
        val defaults = values(Config())
        assertEquals(emptyList<String>(), values(full).filter { (name, value) -> value == defaults[name] }.keys.toList())
        val result = Backup.apply(Config(), content(), replaces = true)
        assertEquals(emptyList<String>(), result.skipped)
        val restored = values(result.config)
        val changed = values(full).filter { (name, value) -> restored[name] != value }.keys
        assertEquals(
            setOf("lockEnabled", "mqttCertPin", "allowPlain", "signedOnly", "signatureChecked", "remoteConfig", "sipRemoteCalls", "lockRemoteUnlock", "photoFolder"),
            changed,
        )
        // Nothing about signatures is in the file, and putting one back leaves them as they are on the tablet.
        assertFalse(Backup.encode(full, alarms).contains("sign", ignoreCase = true))
        val strict = Config(signedOnly = true, signatureChecked = true)
        assertTrue(Backup.apply(strict, content(Config()), replaces = true).config.let { it.signedOnly && it.signatureChecked })
        assertEquals(alarms, content().alarms)
    }

    @Test
    fun aSecondTabletKeepsItsOwnIdentity() {
        val own = Config(deviceId = "zz99zz99", deviceName = "Hall", mqttTopic = "hall")
        val config = Backup.apply(own, content(), replaces = false).config
        assertEquals(listOf("zz99zz99", "Hall", "hall"), listOf(config.deviceId, config.deviceName, config.mqttTopic))
        assertEquals("broker.example", config.mqttHost)
    }

    @Test
    fun allowingUnencryptedConnectionsDoesNotReleaseWhatWasHeldBack() {
        val held = Config(mqttHost = "broker.example", mqttPort = 1883, mqttTls = false, haUrl = "http://ha.example:8123")
        assertEquals(setOf(Forgotten.MqttPassword, Forgotten.HaToken), Forgotten.between(held, held.copy(allowPlain = true)))
        // Only what would go out readable: an encrypted server keeps its secret.
        val mixed = held.copy(mqttTls = true, mqttPort = 8883)
        assertEquals(setOf(Forgotten.HaToken), Forgotten.between(mixed, mixed.copy(allowPlain = true)))
        val safe = mixed.copy(haUrl = "https://ha.example")
        assertEquals(emptySet<Forgotten>(), Forgotten.between(safe, safe.copy(allowPlain = true)))
        // Staying allowed or switching off takes nothing away.
        val allowed = held.copy(allowPlain = true)
        assertEquals(emptySet<Forgotten>(), Forgotten.between(allowed, allowed))
        assertEquals(emptySet<Forgotten>(), Forgotten.between(allowed, held))
    }

    @Test
    fun secretsDoNotFollowToAnotherServer() {
        val full = full.copy(mqttTls = true)
        assertEquals(emptySet<Forgotten>(), Backup.apply(full, content(full), replaces = true).forget)
        assertEquals("AA:BB", Backup.apply(full, content(full), replaces = true).config.mqttCertPin)
        fun forget(from: Config) = Backup.apply(full, content(from), replaces = true).forget
        assertEquals(setOf(Forgotten.HaToken), forget(full.copy(haUrl = "http://ha.example")))
        assertEquals(setOf(Forgotten.SipPassword), forget(full.copy(sipServer = "other.example")))
        val other = Backup.apply(full, content(full.copy(mqttHost = "other.example")), replaces = true)
        assertEquals(setOf(Forgotten.MqttPassword), other.forget)
        assertEquals("", other.config.mqttCertPin)
        assertTrue(Forgotten.MqttPassword in forget(full.copy(mqttTls = false)))
    }

    @Test
    fun aTokenWithoutAnAddressDoesNotFollowTheDashboard() {
        val result = Backup.apply(Config(), content(Config(dashboardUrl = "https://other.example/x")), replaces = true)
        assertTrue(Forgotten.HaToken in result.forget)
        assertEquals("https://other.example", result.config.haUrl)
        // Restoring does not turn a dashboard that came over MQTT into the address of the token either.
        val foreign = Config(dashboardUrl = "https://other.example/x")
        assertEquals("", Backup.apply(foreign, content(foreign), replaces = true).config.haUrl)
        val own = Config(haUrl = "https://ha.example")
        assertFalse(Forgotten.HaToken in Backup.apply(own, content(), replaces = true).forget)
    }

    @Test
    fun newServersAreNamed() {
        assertEquals(emptyList<String>(), Backup.newServers(full, content()))
        assertEquals(listOf("other.example"), Backup.newServers(full, content(full.copy(mqttHost = "other.example"))))
        assertEquals(listOf("https://ha.example", "broker.example", "pbx.example"), Backup.newServers(Config(), content()))
    }

    @Test
    fun aFileDoesNotOpenTheMicrophoneToHomeAssistant() {
        val streaming = full.copy(assistWakeWordModel = WakeWord.HomeAssistant)
        val result = Backup.apply(Config(), content(streaming), replaces = true)
        assertEquals(listOf("assist_wake_word_model"), result.skipped)
        assertTrue(result.config.assistWakeWordModel.onDevice)
        assertEquals(WakeWord.HomeAssistant, Backup.apply(streaming, content(streaming), replaces = true).config.assistWakeWordModel)
    }

    @Test
    fun aFileMadeToBreakTheLauncherIsRefusedOrCutShort() {
        val deep = "[".repeat(100_000) + "]".repeat(100_000)
        assertNull(Backup.parse(Backup.encode(full, alarms).replace("\"wall\"", deep)))
        assertTrue(Backup.parse(Backup.encode(full.copy(deviceName = "[[[[[[[[[[[[[[[[[[[[[[[["), alarms)) != null)
        val unknown = (1..500).joinToString("") { "\"${"k".repeat(200)}$it\": 1," }
        val result = Backup.apply(Config(), Backup.parse(Backup.encode(full, alarms).replace("\"mode\"", unknown + "\"mode\""))!!, replaces = true)
        assertTrue(result.skipped.size <= 10 && result.skipped.all { it.length <= 40 })
    }

    @Test
    fun aFileGivesNoPermissions() {
        val strict = Config(remoteConfig = false, lockRemoteUnlock = false, sipRemoteCalls = false, allowPlain = false)
        val open = content(Config(remoteConfig = true, lockRemoteUnlock = true, sipRemoteCalls = true, allowPlain = true))
        val config = Backup.apply(strict, open, replaces = true).config
        assertFalse(config.remoteConfig || config.lockRemoteUnlock || config.sipRemoteCalls || config.allowPlain)
        assertFalse(Backup.apply(Config(allowPlain = true), content(Config()), replaces = true).config.allowPlain)
    }

    @Test
    fun aFileDoesNotWidenWhatALockedPanelDoes() {
        val strict = Config(sipAnswerLocked = false)
        assertFalse(Backup.apply(strict, content(Config(sipAnswerLocked = true)), replaces = true).config.sipAnswerLocked)
        assertFalse(Backup.apply(Config(sipAnswerLocked = true), content(strict), replaces = true).config.sipAnswerLocked)
    }

    @Test
    fun aFileIsNoLooserThanTheSetupPage() {
        fun restored(config: Config) = Backup.apply(Config(), content(config), replaces = true)
        assertEquals("", restored(Config(sipServer = "pbx.example@evil.example")).config.sipServer)
        assertEquals("", restored(Config(sipDoorNumber = "30 31")).config.sipDoorNumber)
        assertEquals("", restored(Config(sipDoorNumber = "3".repeat(65))).config.sipDoorNumber)
        assertEquals(emptyList<String>(), restored(Config(sipDoorButtons = listOf("Door=#1", "no keys"))).config.sipDoorButtons)
        assertEquals("", restored(Config(mqttHost = "b".repeat(256))).config.mqttHost)
        assertEquals("", restored(Config(mqttUser = "u".repeat(256))).config.mqttUser)
        assertTrue("sip_server" in restored(Config(sipServer = "a@b")).skipped)
    }

    @Test
    fun anAlarmFromAFileRingsNoAddressInTheNetwork() {
        fun tone(stored: String) = Backup.parse(Backup.encode(full, listOf(Alarm("a", hour = 6, minute = 0, tone = stored))))!!.alarms.single().tone
        assertEquals("content://media/internal/audio/media/7", tone("content://media/internal/audio/media/7"))
        assertEquals("", tone("https://elsewhere.example/sound.mp3"))
        assertEquals("", tone("file:///data/x"))
    }

    @Test
    fun secretsAreNotInTheFile() {
        val text = Backup.encode(full, alarms)
        assertFalse(full.photoFolder in text)
        assertFalse("AA:BB" in text)
        assertFalse("password" in text || "token" in text || "pattern" in text)
    }

    @Test
    fun badValuesAreNamedAndTheRestIsTaken() {
        val text = Backup.encode(full, alarms).replace("8884", "99999").replace("\"broker.example\"", "\"bro ker\"").replace("\"wall\"", "\"wing\"")
        val result = Backup.apply(Config(), Backup.parse(text)!!, replaces = true)
        assertEquals(listOf("mode", "mqtt_host", "mqtt_port"), result.skipped)
        assertEquals("", result.config.mqttHost)
        assertEquals("Kitchen", result.config.deviceName)
        val picture = Backup.apply(Config(), content(full.copy(background = "local")), replaces = true)
        assertEquals(listOf("background"), picture.skipped)
    }

    @Test
    fun otherFilesAreRefused() {
        for (text in listOf("", "[]", "{}", "no", """{"kiolauncher_backup":1}""", Backup.encode(full, alarms).replace("\"kiolauncher_backup\": 1", "\"kiolauncher_backup\": 2"))) {
            assertNull(Backup.parse(text))
        }
    }
}
