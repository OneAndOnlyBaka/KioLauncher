// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import androidx.compose.runtime.mutableStateOf
import io.github.oneandonlybaka.kiolauncher.data.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFormStateTest {
    /** The form as it opens on [config], field for field as the settings screen fills it. */
    private fun form(config: Config = Config(), hasPattern: Boolean = false) = SettingsFormState(
        mode = mutableStateOf(config.mode),
        dashboardUrl = mutableStateOf(config.dashboardUrl),
        deviceName = mutableStateOf(config.deviceName),
        mqttHost = mutableStateOf(config.mqttHost),
        mqttPort = mutableStateOf(config.mqttPort.toString()),
        mqttTls = mutableStateOf(config.mqttTls),
        mqttUser = mutableStateOf(config.mqttUser),
        mqttTopic = mutableStateOf(config.mqttTopic),
        mqttPassword = mutableStateOf(""),
        mqttPasswordEdited = mutableStateOf(false),
        assistEnabled = mutableStateOf(config.assistEnabled),
        haUrl = mutableStateOf(config.haUrl),
        opened = Config(
            dashboardUrl = config.dashboardUrl,
            restDashboardUrl = config.restDashboardUrl,
            haUrl = config.haUrl,
        ),
        haToken = mutableStateOf(""),
        haTokenEdited = mutableStateOf(false),
        assistWakeWord = mutableStateOf(config.assistWakeWord),
        assistWakeWordModel = mutableStateOf(config.assistWakeWordModel),
        assistWhenLocked = mutableStateOf(config.assistWhenLocked),
        assistEchoCancel = mutableStateOf(config.assistEchoCancel),
        playerEntity = mutableStateOf(config.playerEntity),
        motionEnabled = mutableStateOf(config.motionEnabled),
        motionSensitivity = mutableStateOf(config.motionSensitivity),
        motionWake = mutableStateOf(config.motionWake),
        autoBrightness = mutableStateOf(config.autoBrightness),
        autoBrightnessMin = mutableStateOf(config.autoBrightnessMin.toString()),
        autoBrightnessMax = mutableStateOf(config.autoBrightnessMax.toString()),
        proximityWake = mutableStateOf(config.proximityWake),
        clockShowTitle = mutableStateOf(config.clockShowTitle),
        weatherEntity = mutableStateOf(config.weatherEntity),
        hideStatusBar = mutableStateOf(config.hideStatusBar),
        showBattery = mutableStateOf(config.showBattery),
        background = mutableStateOf(config.background),
        backgroundDim = mutableStateOf(config.backgroundDim.toFloat()),
        backgroundBlur = mutableStateOf(config.backgroundBlur.toFloat()),
        allowPlain = mutableStateOf(config.allowPlain),
        signedOnly = mutableStateOf(config.signedOnly),
        remoteConfig = mutableStateOf(config.remoteConfig),
        backgroundImportFailed = mutableStateOf(false),
        showLicenses = mutableStateOf(false),
        clockStyle = mutableStateOf(config.clockStyle),
        clockColor = mutableStateOf(config.clockColor),
        forestColor = mutableStateOf(config.forestColor),
        photoFolder = mutableStateOf(config.photoFolder),
        photoSeconds = mutableStateOf(config.photoSeconds.toString()),
        photoCaptions = mutableStateOf(config.photoCaptions),
        sipEnabled = mutableStateOf(config.sipEnabled),
        sipServer = mutableStateOf(config.sipServer),
        sipUser = mutableStateOf(config.sipUser),
        sipPassword = mutableStateOf(""),
        sipTransport = mutableStateOf(config.sipTransport),
        sipCert = mutableStateOf(config.sipCert),
        doors = mutableStateOf(DoorDraft.all(config.doors)),
        doorPasswords = mutableStateOf(emptyMap()),
        sipTargets = mutableStateOf(config.sipTargets.joinToString("\n")),
        sipAnswerLocked = mutableStateOf(config.sipAnswerLocked),
        sipRemoteCalls = mutableStateOf(config.sipRemoteCalls),
        intercomEnabled = mutableStateOf(config.intercomEnabled),
        lockRemoteUnlock = mutableStateOf(config.lockRemoteUnlock),
        mqttCertPin = mutableStateOf(config.mqttCertPin),
        colorTheme = mutableStateOf(config.colorTheme),
        accentColor = mutableStateOf(config.accentColor),
        iconPack = mutableStateOf(config.iconPack),
        restDisplay = mutableStateOf(config.restDisplay),
        restDashboardUrl = mutableStateOf(config.restDashboardUrl),
        idleSeconds = mutableStateOf(config.idleSeconds.toString()),
        lockEnabled = mutableStateOf(config.lockEnabled),
        hasPattern = mutableStateOf(hasPattern),
        showPatternSetup = mutableStateOf(false),
        hasRecovery = mutableStateOf(false),
        showRecoverySetup = mutableStateOf(false),
        timerTone = mutableStateOf(config.timerTone),
        timersOnLock = mutableStateOf(config.timersOnLock),
        homeAfterLock = mutableStateOf(config.homeAfterLock),
        appNotifications = mutableStateOf(config.appNotifications),
        pauseVideoOnLeave = mutableStateOf(config.pauseVideoOnLeave),
        playerAutostart = mutableStateOf(config.playerAutostart),
        showTimerTonePicker = mutableStateOf(false),
        clockLine1 = mutableStateOf(config.clockLines.getOrNull(0).orEmpty()),
        clockLine2 = mutableStateOf(config.clockLines.getOrNull(1).orEmpty()),
        clockLine3 = mutableStateOf(config.clockLines.getOrNull(2).orEmpty()),
        hiddenEntitiesText = mutableStateOf(config.hiddenEntities.joinToString(",")),
        idleDimSeconds = mutableStateOf(config.idleDimSeconds.toString()),
        idleDimBrightness = mutableStateOf(config.idleDimBrightness.toString()),
        nightSchedule = mutableStateOf(config.nightSchedule),
        nightStart = mutableStateOf(config.nightStart),
        nightEnd = mutableStateOf(config.nightEnd),
        nightBrightness = mutableStateOf(config.nightBrightness.toString()),
        nightClockStyle = mutableStateOf(config.nightClockStyle),
        nightClockColor = mutableStateOf(config.nightClockColor),
        screenTimeoutSeconds = mutableStateOf(config.screenTimeoutSeconds?.toString().orEmpty()),
    )

    private val stored = Config(
        deviceId = "ab12cd34", deviceName = "Hall", mqttHost = "broker.example", mqttPort = 8884, mqttTopic = "hall", dashboardUrl = "https://ha.example/lovelace/0",
        haUrl = "https://ha.example", restDashboardUrl = "https://ha.example/rest", accentColor = "#AABBCC", background = "#102030", idleSeconds = 60,
        photoSeconds = 90, weatherEntity = "weather.home", autoBrightnessMin = 10, autoBrightnessMax = 80, idleDimSeconds = 30, idleDimBrightness = 7,
        screenTimeoutSeconds = 90, nightStart = "21:00", nightEnd = "07:00", nightBrightness = 9, playerEntity = "media_player.hall",
        clockLines = listOf("one", "", "three"), hiddenEntities = setOf("battery"), sipDoorButtons = listOf("Door=#1"), sipTargets = listOf("Office=20"),
    )

    @Test
    fun aFormNobodyTouchedSavesWhatIsStored() {
        assertEquals(stored, form(stored).draft(stored))
        assertEquals(Config(), form().draft(Config()))
    }

    @Test
    fun aFieldThatMeansNothingAtTheMomentKeepsWhatIsStored() {
        val form = form(stored)
        form.mqttHost = "a b"
        form.mqttPort = "70000"
        form.mqttTopic = "a/#"
        form.dashboardUrl = "ftp://x"
        form.restDashboardUrl = "javascript:alert(1)"
        form.accentColor = "red"
        form.background = "nonsense"
        form.idleSeconds = "-1"
        form.photoSeconds = "5"
        form.weatherEntity = "light.x"
        form.autoBrightnessMin = "101"
        form.autoBrightnessMax = "x"
        form.idleDimSeconds = ""
        form.idleDimBrightness = "200"
        form.screenTimeoutSeconds = "3"
        form.nightStart = "25:00"
        form.nightEnd = "ab"
        form.nightBrightness = "-3"
        form.playerEntity = "light.x"
        assertEquals(stored, form.draft(stored))
        // And it does not keep a switch elsewhere from being taken over.
        form.showBattery = !stored.showBattery
        assertEquals(stored.copy(showBattery = !stored.showBattery), form.draft(stored))
    }

    @Test
    fun theLockIsOnOnlyWithAPattern() {
        val without = form(Config(lockEnabled = true), hasPattern = false)
        assertFalse(without.draft(Config(lockEnabled = true)).lockEnabled)
        val with = form(Config(), hasPattern = true)
        assertFalse(with.draft(Config()).lockEnabled)
        with.lockEnabled = true
        assertTrue(with.draft(Config()).lockEnabled)
        with.hasPattern = false
        assertFalse(with.draft(Config()).lockEnabled)
    }

    @Test
    fun anAcceptedCertificateGoesWithTheEncryption() {
        val trusting = Config(mqttTls = true, mqttCertPin = "AA:BB")
        val form = form(trusting)
        assertEquals("AA:BB", form.draft(trusting).mqttCertPin)
        form.mqttTls = false
        assertEquals("", form.draft(trusting).mqttCertPin)
        val phone = Config(sipTransport = "tls", sipCert = "AAAA")
        val other = form(phone)
        assertEquals("AAAA", other.draft(phone).sipCert)
        other.sipTransport = "tcp"
        assertEquals("", other.draft(phone).sipCert)
    }

    @Test
    fun theBrightestIsNotBelowTheDarkest() {
        val form = form(stored)
        form.autoBrightnessMax = "5"
        assertNull(form.autoBrightnessMaxNumber)
        assertEquals(80, form.draft(stored).autoBrightnessMax)
        form.autoBrightnessMin = "5"
        assertEquals(5, form.draft(stored).autoBrightnessMax)
        // Raising both: the darkest is typed first and waits until the brightest has followed.
        val raised = form(stored)
        raised.autoBrightnessMin = "90"
        assertEquals(10 to 80, raised.draft(stored).let { it.autoBrightnessMin to it.autoBrightnessMax })
        raised.autoBrightnessMax = "95"
        assertEquals(90 to 95, raised.draft(stored).let { it.autoBrightnessMin to it.autoBrightnessMax })
        // What Home Assistant has stored the wrong way round is not made worse by opening the form.
        val odd = stored.copy(autoBrightnessMin = 90, autoBrightnessMax = 80)
        assertEquals(odd, form(odd).draft(odd))
    }

    @Test
    fun theTokenDoesNotFollowADashboardThatCameFromOutside() {
        // The dashboard was all the tablet knew when the form opened: it may have come over MQTT.
        val foreign = Config(dashboardUrl = "https://foreign.example/x")
        assertEquals("", form(foreign).draft(foreign).haUrl)
        assertEquals("https://foreign.example", form(foreign).haUrlToConfirm)
        // Entered here, the server of the dashboard is written down for Home Assistant.
        val typed = form()
        typed.dashboardUrl = "ha.example:8123/lovelace"
        assertEquals("http://ha.example:8123", typed.draft(Config()).haUrl)
        assertEquals("", typed.haUrlToConfirm)
        // An address of its own stays, wherever the dashboard goes.
        val own = form(stored)
        own.dashboardUrl = "https://elsewhere.example/x"
        assertEquals("https://ha.example", own.draft(stored).haUrl)
        own.haUrl = "not an address at all"
        assertEquals("https://ha.example", own.draft(stored).haUrl)
    }

    @Test
    fun textsAreTidiedBeforeTheyAreStored() {
        val form = form()
        form.deviceName = "  Hall  "
        form.mqttHost = " broker.example "
        form.mqttPort = " 8884 "
        form.accentColor = " aabbcc "
        form.clockLine1 = " one "
        form.clockLine2 = "y".repeat(Config.MAX_CLOCK_LINE + 5)
        form.clockLine3 = "   "
        form.change(form.doors.first().copy(buttons = "\n Door=#1 \r\n\n"))
        form.sipTargets = "Office=20\n\nShop=21"
        form.screenTimeoutSeconds = " "
        val draft = form.draft(Config(screenTimeoutSeconds = 90))
        assertEquals("Hall", draft.deviceName)
        assertEquals("broker.example", draft.mqttHost)
        assertEquals(8884, draft.mqttPort)
        assertEquals("#AABBCC", draft.accentColor)
        assertEquals(listOf("one", "y".repeat(Config.MAX_CLOCK_LINE)), draft.clockLines)
        assertEquals(listOf("Door=#1"), draft.sipDoorButtons)
        assertEquals(listOf("Office=20", "Shop=21"), draft.sipTargets)
        assertNull(draft.screenTimeoutSeconds)
    }

    @Test
    fun entitiesAreHiddenAndShownOneByOne() {
        val form = form(stored)
        form.showEntity("light", shown = false)
        form.showEntity("light", shown = false)
        assertEquals(setOf("battery", "light"), form.draft(stored).hiddenEntities)
        form.showEntity("battery", shown = true)
        form.showEntity("never hidden", shown = true)
        assertEquals(setOf("light"), form.hiddenEntities)
        form.showEntity("light", shown = true)
        assertEquals(emptySet<String>(), form.draft(stored).hiddenEntities)
    }

    /** A backup leaves out what breaks these rules, so the form must not store it in the first place. */
    @Test
    fun theTelephoneKeepsWhatIsStoredWhileAFieldBreaksTheRulesOfSetupPageAndBackup() {
        val kept = Config(
            sipServer = "pbx.example",
            sipUser = "panel",
            sipDoorButtons = listOf("Door=#1"),
            sipTargets = listOf("Office=20"),
        )
        val form = form(kept)
        assertTrue(form.sipServerValid && form.sipUserValid && form.doors.first().buttonsValid && form.sipTargetsValid)

        form.sipServer = "panel@pbx.example"
        form.sipUser = "panel:secret"
        form.change(form.doors.first().copy(buttons = "Door=#1\nno keys here"))
        form.sipTargets = (1..9).joinToString("\n") { "Room $it=2$it" }
        assertFalse(form.sipServerValid)
        assertFalse(form.sipUserValid)
        assertFalse(form.doors.first().buttonsValid)
        assertFalse(form.sipTargetsValid)
        assertEquals(kept, form.draft(kept))

        form.sipTargets = "Room=" + "1".repeat(100)
        assertFalse(form.sipTargetsValid)
        form.sipTargets = "Nobody"
        assertFalse(form.sipTargetsValid)
        form.sipServer = "pbx.example/path"
        assertFalse(form.sipServerValid)
        form.sipServer = "x".repeat(256)
        assertFalse(form.sipServerValid)
        form.sipUser = "u".repeat(65)
        assertFalse(form.sipUserValid)

        form.sipServer = "pbx.example:5061"
        form.sipUser = "panel2"
        form.change(form.doors.first().copy(buttons = "Door=#1\nGarage=#2"))
        form.sipTargets = (1..8).joinToString("\n") { "Room $it=2$it" }
        val draft = form.draft(kept)
        assertEquals("pbx.example:5061", draft.sipServer)
        assertEquals("panel2", draft.sipUser)
        assertEquals(listOf("Door=#1", "Garage=#2"), draft.sipDoorButtons)
        assertEquals(8, draft.sipTargets.size)
    }

    @Test
    fun namesAreNoLongerThanABackupBringsBack() {
        val form = form()
        form.deviceName = "n".repeat(100)
        form.mqttUser = "u".repeat(300)
        form.mqttHost = "h".repeat(256)
        form.change(form.doors.first().copy(number = "1".repeat(100)))
        form.change(form.doors.first().copy(camera = "rtsp://user:secret@cam.example/"))
        val draft = form.draft(Config(mqttHost = "broker.example"))
        assertEquals(64, draft.deviceName.length)
        assertEquals(255, draft.mqttUser.length)
        assertEquals("broker.example", draft.mqttHost)
        assertEquals(64, draft.sipDoorNumber.length)
        assertEquals("", draft.doorCamera)
    }

    @Test
    fun doorsAreAddedIntoTheFirstFreePlaceAndRemovedWithTheirPassword() {
        val before = Config(sipDoorNumber = "20", moreDoors = listOf(DoorStation(2, "Garden", "21"), DoorStation(4, "Garage", "23")))
        val form = form(before)
        assertEquals(before, form.draft(before))
        form.addDoor()
        assertEquals(listOf(1, 2, 3, 4), form.doors.map { it.slot })
        // Nothing entered yet: nothing to store.
        assertEquals(before, form.draft(before))
        form.change(form.doors[2].copy(name = " Yard ", number = "22", buttons = "Gate=#4", camera = "rtsp://user:pw@cam.example/"))
        assertEquals(DoorStation(3, "Yard", "22", buttons = listOf("Gate=#4")), form.draft(before).door(3))
        form.typeDoorPassword(2, "secret")
        form.removeDoor(2)
        assertTrue(form.doorPasswords.isEmpty())
        assertEquals(listOf(1, 3, 4), form.draft(before).doors.map { it.slot })
        repeat(5) { form.addDoor() }
        assertFalse(form.canAddDoor)
        assertEquals(6, form.doors.size)
    }
}
