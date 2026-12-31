// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord

/** Every setting set to something else than it is in a new installation. */
internal val everythingChanged = Config(
    tiles = listOf("org.example.one", "org.example.two"), mode = Mode.Wall, dashboardUrl = "https://ha.example:8123/lovelace/0",
    deviceId = "idsentinel", deviceName = "Küche \"2\"", mqttHost = "broker.sentinel", mqttPort = 1883, mqttTls = false, allowPlain = true,
    signedOnly = false, signatureChecked = true, mqttUser = "user.sentinel", mqttTopic = "TopicSentinel", background = "#102030",
    backgroundDim = 0, backgroundBlur = 25, remoteConfig = true, lockEnabled = true, restDisplay = RestDisplay.Dashboard,
    restDashboardUrl = "https://ha.example:8123/lovelace/night", clockStyle = ClockStyle.Forest, clockColor = ClockColor.Amber,
    forestColor = ClockColor.Blue, photoFolder = "content://folder.sentinel/tree", photoSeconds = 3600, photoCaptions = false,
    colorTheme = ColorTheme.Black, accentColor = "#FF8800", iconPack = "org.example.icons", idleSeconds = 86_400,
    clockLines = listOf("", "two", "🌡 21 °C"), hiddenEntities = setOf("battery", "ip_address"), idleDimSeconds = 1, idleDimBrightness = 100,
    screenTimeoutSeconds = 10, nightSchedule = true, nightStart = "23:59", nightEnd = "00:00", nightBrightness = 0, nightClockStyle = null,
    nightClockColor = null, timerTone = "content://media/internal/audio/media/7", timersOnLock = false, homeAfterLock = true,
    appNotifications = false, pauseVideoOnLeave = false, playerAutostart = true, assistEnabled = true, sipEnabled = true,
    sipServer = "pbx.sentinel", sipUser = "sipuser.sentinel", sipTransport = "tls", sipCert = "cert.sentinel", sipDoorNumber = "**610", doorCamera = "rtsp://camera.sentinel/stream", doorCameraUser = "camuser.sentinel",
    sipDoorButtons = listOf("Front door=#1"), sipDoorName = "Street", sipDoorCall = "**612",
    moreDoors = listOf(DoorStation(3, "Garden", "**613", "**614", listOf("Gate=#4"), "rtsp://camera3.sentinel/stream", "camuser3.sentinel")),
    sipTargets = listOf("Office=**611"), sipAnswerLocked = false, sipRemoteCalls = true, intercomEnabled = true, lockRemoteUnlock = true, mqttCertPin = "AA:BB:pin.sentinel",
    haUrl = "https://ha.example:8123", assistPipeline = "01hpipeline", assistDevice = "0a1b2c", assistWakeWord = true, assistWakeWordModel = WakeWord.HomeAssistant,
    assistWhenLocked = true, assistEchoCancel = true, playerEntity = "media_player.kitchen", motionEnabled = true, motionSensitivity = 3,
    motionWake = false, autoBrightness = true, autoBrightnessMin = 100, autoBrightnessMax = 0, proximityWake = true, clockShowTitle = true,
    weatherEntity = "weather.home", hideStatusBar = false, showBattery = true,
)
