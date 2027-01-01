// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
        sipEnabled = true, sipServer = "pbx.example", sipUser = "12", sipTransport = "tls", sipCert = "AAAA", sipDoorNumber = "30",
        doorCamera = "rtsp://cam.example/stream", doorCameraUser = "cam",
        sipDoorName = "Street", sipDoorCall = "31", moreDoors = listOf(DoorStation(4, "Garden", "40", "41", listOf("Gate=#2"), "http://cam4.example/x", "cam4")),
        sipDoorButtons = listOf("Door=#1"), sipTargets = listOf("Office=**611"), sipAnswerLocked = false, sipRemoteCalls = true, intercomEnabled = true,
        lockRemoteUnlock = true, mqttCertPin = "AA:BB", haUrl = "https://ha.example", assistPipeline = "p1", assistDevice = "0a1b", assistWakeWord = true,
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
            setOf("lockEnabled", "mqttCertPin", "sipCert", "allowPlain", "signedOnly", "signatureChecked", "remoteConfig", "sipRemoteCalls", "intercomEnabled", "lockRemoteUnlock", "photoFolder"),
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
        // Nor does the voice assistant take it for the other one, in another room.
        assertEquals("", config.assistDevice)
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
        assertEquals(setOf(Forgotten.DoorCameraPassword), forget(full.copy(doorCamera = "rtsp://other.example/stream")))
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
        assertEquals(listOf("https://ha.example", "broker.example", "pbx.example", "rtsp://cam.example:554", "http://cam4.example:80"), Backup.newServers(Config(), content()))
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
        val strict = Config(remoteConfig = false, lockRemoteUnlock = false, sipRemoteCalls = false, intercomEnabled = false, allowPlain = false)
        val open = content(Config(remoteConfig = true, lockRemoteUnlock = true, sipRemoteCalls = true, intercomEnabled = true, allowPlain = true))
        val config = Backup.apply(strict, open, replaces = true).config
        assertFalse(config.remoteConfig || config.lockRemoteUnlock || config.sipRemoteCalls || config.intercomEnabled || config.allowPlain)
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
        assertEquals("", restored(Config(doorCamera = "rtsp://user:secret@cam.example/")).config.doorCamera)
        assertEquals("", restored(Config(doorCameraUser = "u".repeat(101))).config.doorCameraUser)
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

    /** A file somebody wrote by hand: only what is given stands in it. */
    private fun written(tablet: String = "{}", settings: String = "{}", more: String = "\"alarms\":[]") =
        Backup.parse("""{"kiolauncher_backup":1,"settings":$settings,"tablet":$tablet,$more}""")!!

    @Test
    fun whatIsSetAtTheTabletOnlyIsTakenFromNoPartOfAFile() {
        val on = """{"lock_enabled":true,"signed_only":true,"signature_checked":true,"photo_folder":"uploads","mqtt_cert_pin":"AA:BB","sip_cert":"AAAA","sipCert":"AAAA",
            "pattern":"1234","recovery_password":"x","mqtt_password":"x","ha_token":"x","sip_password":"x","signature_key":"x","setup_identity":"x"}"""
        for (content in listOf(written(tablet = on), written(settings = on), written(on, on))) {
            assertEquals(Config(), Backup.apply(Config(), content, replaces = true).config)
        }
        val strict = Config(lockEnabled = true, signedOnly = true, signatureChecked = true, photoFolder = "uploads", mqttTls = true, mqttCertPin = "AA:BB",
            sipTransport = "tls", sipCert = "AAAA")
        val off = """{"lock_enabled":false,"signed_only":false,"signature_checked":false,"photo_folder":"","mqtt_cert_pin":"","sip_cert":""}"""
        assertEquals(strict, Backup.apply(strict, written(off, off), replaces = true).config)
    }

    @Test
    fun permissionsAreGivenInNoPartOfAFileAndInNoWayOfWritingThem() {
        val keys = listOf("allow_plain", "remote_config", "lock_remote_unlock", "sip_remote_calls", "sip_answer_locked", "intercom_enabled")
        val strict = Config(allowPlain = false, remoteConfig = false, lockRemoteUnlock = false, sipRemoteCalls = false, sipAnswerLocked = false)
        for (value in listOf("true", "\"true\"", "\"on\"", "1", "null", "[true]", "{\"a\":true}")) {
            val all = keys.joinToString(",", "{", "}") { "\"$it\":$value" }
            for (content in listOf(written(tablet = all), written(settings = all), written(all, all))) {
                assertEquals(value, strict, Backup.apply(strict, content, replaces = true).config)
                assertEquals(value, strict, Backup.apply(strict, content, replaces = false).config)
            }
        }
        // Taking them away works from either part.
        val open = Config(allowPlain = true, remoteConfig = true, lockRemoteUnlock = true, sipRemoteCalls = true, sipAnswerLocked = true, intercomEnabled = true)
        val none = keys.joinToString(",", "{", "}") { "\"$it\":false" }
        assertEquals(strict, Backup.apply(open, written(tablet = none), replaces = false).config)
        assertEquals(strict, Backup.apply(open, written(settings = none), replaces = false).config)
    }

    @Test
    fun aSecondTabletKeepsItsIdentityWhereverTheFileNamesAnother() {
        val own = Config(deviceId = "ab12cd34", deviceName = "Hall", mqttTopic = "hall")
        val other = """{"device_id":"ef56ab78","device_name":"Kitchen","mqtt_topic":"kitchen"}"""
        for (content in listOf(written(tablet = other), written(settings = other))) {
            assertEquals(own, Backup.apply(own, content, replaces = false).config)
            assertEquals(Config(deviceId = "ef56ab78", deviceName = "Kitchen", mqttTopic = "kitchen"), Backup.apply(own, content, replaces = true).config)
        }
    }

    @Test
    fun aValueOfTheWrongKindIsNamedAndChangesNothing() {
        val wrong = listOf(
            "mqtt_host" to "\"a b\"", "mqtt_host" to "\"a/b\"", "mqtt_host" to "\"a\\u0000b\"", "mqtt_host" to "[\"a\"]", "mqtt_host" to "null",
            "mqtt_port" to "0", "mqtt_port" to "65536", "mqtt_port" to "-1", "mqtt_port" to "1.5", "mqtt_port" to "\"x\"", "mqtt_port" to "true",
            "mqtt_tls" to "\"true\"", "mqtt_tls" to "1", "mqtt_user" to "\"a\\nb\"",
            "dashboard_url" to "\"javascript:alert(1)\"", "dashboard_url" to "\"file:///sdcard/x.html\"", "rest_dashboard_url" to "\"ftp://x\"",
            "ha_url" to "\"intent://x\"", "ha_url" to "\"https://\"", "ha_url" to "{}",
            "sip_enabled" to "\"yes\"", "sip_transport" to "\"ws\"", "sip_user" to "\"a@b\"", "sip_server" to "\"a b\"",
            "sip_door_buttons" to (1..51).joinToString(",", "[", "]") { "\"Door $it=#1\"" }, "sip_door_buttons" to "[1]", "sip_door_buttons" to "\"Door=#1\"",
            "sip_targets" to (1..9).joinToString(",", "[", "]") { "\"Room $it=2$it\"" }, "sip_targets" to "[\"nobody\"]", "sip_targets" to "{}",
            "timer_tone" to "\"https://elsewhere.example/a.mp3\"", "timer_tone" to "\"file:///data/x\"", "background" to "\"local\"",
            "assist_wake_word_model" to "\"nobody\"",
            "device_id" to "\"a/b\"", "device_id" to "\"\"", "device_name" to "\"${"n".repeat(65)}\"", "mqtt_topic" to "\"a/#\"",
        )
        for ((key, value) in wrong) {
            for (content in listOf(written(tablet = "{\"$key\":$value}"), written(settings = "{\"$key\":$value}"))) {
                val result = Backup.apply(Config(), content, replaces = true)
                assertEquals("$key: ${value.take(40)}", listOf(key), result.skipped)
                assertEquals("$key: ${value.take(40)}", Config(), result.config)
            }
        }
    }

    @Test
    fun whatBelongsToTheTabletPartIsJudgedOnceInTheSharedPartToo() {
        val tablet = (Json.parseToJsonElement(Backup.encode(full, alarms)) as JsonObject)["tablet"] as JsonObject
        val moved = Backup.apply(Config(), written(settings = tablet.toString()), replaces = true)
        assertEquals(emptyList<String>(), moved.skipped)
        assertEquals(Backup.apply(Config(), written(tablet = tablet.toString()), replaces = true).config, moved.config)
        for (key in tablet.keys) {
            for (content in listOf(written(settings = "{\"$key\":{}}"), written("{\"$key\":{}}", "{\"$key\":{}}"))) {
                assertEquals(key, listOf(key), Backup.apply(Config(), content, replaces = true).skipped)
            }
        }
        assertEquals(listOf("nothing_known"), Backup.apply(Config(), written(settings = """{"nothing_known":1}"""), replaces = true).skipped)
    }

    @Test
    fun aRangeTheWrongWayRoundIsNamedOnce() {
        val result = Backup.apply(Config(), written(settings = """{"auto_brightness_min":"x","auto_brightness_max":0}"""), replaces = true)
        assertEquals(result.skipped.distinct(), result.skipped)
    }

    @Test
    fun aFileThatIsCutOffOrShapedOtherwiseIsNoBackup() {
        val text = Backup.encode(full, alarms)
        for (length in text.indices step 5) assertNull("$length", Backup.parse(text.take(length)))
        assertNull(Backup.parse(text + text))
        fun shaped(version: String = "1", settings: String = "{}", tablet: String = "{}", alarms: String = "[]") =
            Backup.parse("""{"kiolauncher_backup":$version,"settings":$settings,"tablet":$tablet,"alarms":$alarms}""")
        assertTrue(shaped() != null)
        for (version in listOf("0", "-1", "2", "1.5", "true", "null", "[1]", "{}")) assertNull(version, shaped(version = version))
        assertNull(shaped(settings = "[]"))
        assertNull(shaped(settings = "\"x\""))
        assertNull(shaped(tablet = "[]"))
        assertNull(shaped(tablet = "null"))
        assertNull(shaped(alarms = "{}"))
        assertNull(shaped(alarms = "null"))
        assertNull(Backup.parse("""{"kiolauncher_backup":1,"settings":{},"tablet":{}}"""))
        // Alarms that are none are left out; the rest of the file still counts.
        assertEquals(0, shaped(alarms = "[1,\"x\",{\"id\":7},[]]")!!.alarms.size)
    }

    @Test
    fun anAcceptedCertificateStaysWithItsBrokerOnly() {
        val trusting = Config(mqttHost = "broker.example", mqttPort = 8883, mqttTls = true, mqttCertPin = "AA:BB")
        fun pin(file: Config) = Backup.apply(trusting, content(file), replaces = true).config.mqttCertPin
        assertEquals("AA:BB", pin(trusting.copy(mqttCertPin = "", deviceName = "Other")))
        assertEquals("", pin(trusting.copy(mqttHost = "elsewhere.example")))
        assertEquals("", pin(trusting.copy(mqttPort = 8884)))
        assertEquals("", pin(trusting.copy(mqttTls = false)))
    }

    @Test
    fun anAcceptedCertificateStaysWithItsTelephoneSystemOnly() {
        val trusting = Config(sipServer = "pbx.example:5061", sipTransport = "tls", sipCert = "AAAA")
        fun cert(file: Config) = Backup.apply(trusting, content(file), replaces = true).config.sipCert
        assertEquals("AAAA", cert(trusting.copy(sipCert = "", deviceName = "Other")))
        // Nor is one taken from a file.
        assertEquals("AAAA", cert(trusting.copy(sipCert = "BBBB")))
        assertEquals("", cert(trusting.copy(sipServer = "elsewhere.example:5061")))
        assertEquals("", cert(trusting.copy(sipServer = "pbx.example:5062")))
        assertEquals("", cert(trusting.copy(sipTransport = "tcp")))
        assertFalse(Backup.encode(trusting, alarms).contains("AAAA"))
    }

    @Test
    fun aFormThatKnewAnotherServerDoesNotGetItsPassword() {
        val known = Config(mqttHost = "old.example", haUrl = "https://old.example", sipServer = "old.example")
        val stored = known.copy(mqttHost = "new.example", haUrl = "https://new.example", sipServer = "new.example")
        val lost = setOf(Forgotten.MqttPassword, Forgotten.HaToken, Forgotten.SipPassword)
        // Somebody typed a name at the tablet while the setup page stored another server.
        assertEquals(lost, Forgotten.byForm(known, stored, known.copy(deviceName = "Hall")))
        // Changed in the form itself, or not at all, they stay.
        assertEquals(emptySet<Forgotten>(), Forgotten.byForm(known, known, stored))
        assertEquals(emptySet<Forgotten>(), Forgotten.byForm(known, known, known.copy(deviceName = "Hall")))
        // A third server typed while another one was stored: the form never showed the one the password is for.
        val third = known.copy(mqttHost = "third.example", haUrl = "https://third.example", sipServer = "third.example")
        assertEquals(lost, Forgotten.byForm(known, stored, third))
        assertEquals(emptySet<Forgotten>(), Forgotten.byForm(known, stored, stored.copy(deviceName = "Hall")))
        // The camera's goes with its address, whoever changes it.
        val camera = known.copy(doorCamera = "rtsp://a.example/1")
        assertEquals(setOf(Forgotten.DoorCameraPassword), Forgotten.byForm(camera, camera, camera.copy(doorCamera = "rtsp://b.example/1")))
    }
}
