// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.device.NightSchedule
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import io.github.oneandonlybaka.kiolauncher.mqtt.Topics
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import io.github.oneandonlybaka.kiolauncher.setup.SetupForm
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.ui.theme.parseAccent
import io.github.oneandonlybaka.kiolauncher.weather.Weather
import java.time.LocalTime

private val PERCENT = 0..100
private val PORTS = 1..65535
private val IDLE_SECONDS = 0..Config.MAX_IDLE_SECONDS

/**
 * What the settings form shows while it is open: its own copy of every value, as it was typed.
 * Numbers and addresses are kept as text; the properties below the fields say what they mean, or
 * that they mean nothing at the moment.
 */
@Stable
internal class SettingsFormState(
    mode: MutableState<Mode>,
    dashboardUrl: MutableState<String>,
    deviceName: MutableState<String>,
    mqttHost: MutableState<String>,
    mqttPort: MutableState<String>,
    mqttTls: MutableState<Boolean>,
    mqttUser: MutableState<String>,
    mqttTopic: MutableState<String>,
    mqttPassword: MutableState<String>,
    mqttPasswordEdited: MutableState<Boolean>,
    assistEnabled: MutableState<Boolean>,
    haUrl: MutableState<String>,
    private val opened: Config,
    haToken: MutableState<String>,
    haTokenEdited: MutableState<Boolean>,
    assistWakeWord: MutableState<Boolean>,
    assistWakeWordModel: MutableState<WakeWord>,
    assistWhenLocked: MutableState<Boolean>,
    assistEchoCancel: MutableState<Boolean>,
    playerEntity: MutableState<String>,
    motionEnabled: MutableState<Boolean>,
    motionSensitivity: MutableState<Int>,
    motionWake: MutableState<Boolean>,
    autoBrightness: MutableState<Boolean>,
    autoBrightnessMin: MutableState<String>,
    autoBrightnessMax: MutableState<String>,
    proximityWake: MutableState<Boolean>,
    clockShowTitle: MutableState<Boolean>,
    weatherEntity: MutableState<String>,
    hideStatusBar: MutableState<Boolean>,
    showBattery: MutableState<Boolean>,
    background: MutableState<String>,
    backgroundDim: MutableState<Float>,
    backgroundBlur: MutableState<Float>,
    allowPlain: MutableState<Boolean>,
    signedOnly: MutableState<Boolean>,
    remoteConfig: MutableState<Boolean>,
    backgroundImportFailed: MutableState<Boolean>,
    showLicenses: MutableState<Boolean>,
    clockStyle: MutableState<ClockStyle>,
    clockColor: MutableState<ClockColor>,
    forestColor: MutableState<ClockColor>,
    photoFolder: MutableState<String>,
    photoSeconds: MutableState<String>,
    photoCaptions: MutableState<Boolean>,
    sipEnabled: MutableState<Boolean>,
    sipServer: MutableState<String>,
    sipUser: MutableState<String>,
    sipPassword: MutableState<String>,
    sipTransport: MutableState<String>,
    sipCert: MutableState<String>,
    sipDoorNumber: MutableState<String>,
    doorCamera: MutableState<String>,
    doorCameraUser: MutableState<String>,
    doorCameraPassword: MutableState<String>,
    sipDoorButtons: MutableState<String>,
    sipTargets: MutableState<String>,
    sipAnswerLocked: MutableState<Boolean>,
    sipRemoteCalls: MutableState<Boolean>,
    intercomEnabled: MutableState<Boolean>,
    lockRemoteUnlock: MutableState<Boolean>,
    mqttCertPin: MutableState<String>,
    colorTheme: MutableState<ColorTheme>,
    accentColor: MutableState<String>,
    iconPack: MutableState<String>,
    restDisplay: MutableState<RestDisplay>,
    restDashboardUrl: MutableState<String>,
    idleSeconds: MutableState<String>,
    lockEnabled: MutableState<Boolean>,
    hasPattern: MutableState<Boolean>,
    showPatternSetup: MutableState<Boolean>,
    hasRecovery: MutableState<Boolean>,
    showRecoverySetup: MutableState<Boolean>,
    timerTone: MutableState<String>,
    timersOnLock: MutableState<Boolean>,
    homeAfterLock: MutableState<Boolean>,
    appNotifications: MutableState<Boolean>,
    pauseVideoOnLeave: MutableState<Boolean>,
    playerAutostart: MutableState<Boolean>,
    showTimerTonePicker: MutableState<Boolean>,
    clockLine1: MutableState<String>,
    clockLine2: MutableState<String>,
    clockLine3: MutableState<String>,
    hiddenEntitiesText: MutableState<String>,
    idleDimSeconds: MutableState<String>,
    idleDimBrightness: MutableState<String>,
    nightSchedule: MutableState<Boolean>,
    nightStart: MutableState<String>,
    nightEnd: MutableState<String>,
    nightBrightness: MutableState<String>,
    nightClockStyle: MutableState<ClockStyle?>,
    nightClockColor: MutableState<ClockColor?>,
    screenTimeoutSeconds: MutableState<String>,
) {
    var mode by mode
    var dashboardUrl by dashboardUrl
    var deviceName by deviceName
    var mqttHost by mqttHost
    var mqttPort by mqttPort
    var mqttTls by mqttTls
    var mqttUser by mqttUser
    var mqttTopic by mqttTopic

    /** Whether the topic prefix has the focus; it is taken over once that is past. */
    var mqttTopicTyping by mutableStateOf(false)

    /** What was typed as the new broker password. The stored one is never shown. */
    var mqttPassword by mqttPassword
    var mqttPasswordEdited by mqttPasswordEdited
    var assistEnabled by assistEnabled
    var haUrl by haUrl

    /** What was typed as the new Home Assistant token. The stored one is never shown. */
    var haToken by haToken
    var haTokenEdited by haTokenEdited
    var assistWakeWord by assistWakeWord
    var assistWakeWordModel by assistWakeWordModel
    var assistWhenLocked by assistWhenLocked
    var assistEchoCancel by assistEchoCancel
    var playerEntity by playerEntity
    var motionEnabled by motionEnabled
    var motionSensitivity by motionSensitivity
    var motionWake by motionWake
    var autoBrightness by autoBrightness
    var autoBrightnessMin by autoBrightnessMin
    var autoBrightnessMax by autoBrightnessMax
    var proximityWake by proximityWake
    var clockShowTitle by clockShowTitle
    var weatherEntity by weatherEntity
    var hideStatusBar by hideStatusBar
    var showBattery by showBattery
    var background by background
    var backgroundDim by backgroundDim
    var backgroundBlur by backgroundBlur
    var allowPlain by allowPlain
    var signedOnly by signedOnly
    var remoteConfig by remoteConfig
    var backgroundImportFailed by backgroundImportFailed
    var showLicenses by showLicenses
    var clockStyle by clockStyle
    var clockColor by clockColor
    var forestColor by forestColor
    var photoFolder by photoFolder
    var photoSeconds by photoSeconds
    var photoCaptions by photoCaptions
    var sipEnabled by sipEnabled
    var sipServer by sipServer
    var sipUser by sipUser

    /** What was typed as the new password of the SIP account; empty leaves the stored one. */
    var sipPassword by sipPassword
    var sipTransport by sipTransport
    var sipCert by sipCert
    var sipDoorNumber by sipDoorNumber

    var doorCamera by doorCamera
    var doorCameraUser by doorCameraUser

    /** What was typed as the new password of the camera; empty leaves the stored one. */
    var doorCameraPassword by doorCameraPassword

    /** One door button on each line. */
    var sipDoorButtons by sipDoorButtons

    /** One number that may be called on each line. */
    var sipTargets by sipTargets
    var sipAnswerLocked by sipAnswerLocked
    var sipRemoteCalls by sipRemoteCalls
    var intercomEnabled by intercomEnabled
    var lockRemoteUnlock by lockRemoteUnlock
    var mqttCertPin by mqttCertPin
    var colorTheme by colorTheme
    var accentColor by accentColor
    var iconPack by iconPack
    var restDisplay by restDisplay
    var restDashboardUrl by restDashboardUrl
    var idleSeconds by idleSeconds
    var lockEnabled by lockEnabled
    var hasPattern by hasPattern
    var showPatternSetup by showPatternSetup

    /** Whether there is a password that removes a forgotten pattern, and whether one is being typed alone, without a new pattern. */
    var hasRecovery by hasRecovery
    var showRecoverySetup by showRecoverySetup
    var timerTone by timerTone
    var timersOnLock by timersOnLock
    var homeAfterLock by homeAfterLock
    var appNotifications by appNotifications
    var pauseVideoOnLeave by pauseVideoOnLeave
    var playerAutostart by playerAutostart
    var showTimerTonePicker by showTimerTonePicker
    var clockLine1 by clockLine1
    var clockLine2 by clockLine2
    var clockLine3 by clockLine3
    private var hiddenEntitiesText by hiddenEntitiesText
    var idleDimSeconds by idleDimSeconds
    var idleDimBrightness by idleDimBrightness
    var nightSchedule by nightSchedule
    var nightStart by nightStart
    var nightEnd by nightEnd
    var nightBrightness by nightBrightness
    var nightClockStyle by nightClockStyle
    var nightClockColor by nightClockColor

    /** Empty leaves the timeout to Android; otherwise 0 or a time that can be set. */
    var screenTimeoutSeconds by screenTimeoutSeconds

    val dashboardUrlNormalized: String? get() = DashboardUrl.normalize(dashboardUrl)
    val mqttHostValid: Boolean get() = hostLike(mqttHost)

    // The telephone's fields follow the rules of the setup page and of a backup: what is stored here must come
    // back from a backup, which leaves out what breaks them.
    val sipServerValid: Boolean get() = hostLike(sipServer) && '@' !in sipServer
    val sipUserValid: Boolean
        get() = sipUser.trim().let { user -> user.length <= SetupForm.MAX_NAME && user.none { it.isWhitespace() || it == '@' || it == ':' } }
    val doorCameraValid: Boolean get() = DoorCameraAddress.isValid(doorCamera.trim())
    val sipDoorButtonsValid: Boolean
        get() = filledLines(sipDoorButtons).let { it.size <= Backup.MAX_BUTTONS && DoorButton.parse(it).size == it.size }
    val sipTargetsValid: Boolean
        get() = filledLines(sipTargets).let { lines ->
            lines.size <= ConfigJson.MAX_CALL_TARGETS && lines.all { it.length <= ConfigJson.MAX_CALL_TARGET_LENGTH } &&
                CallTarget.parse(lines).size == lines.size
        }
    val mqttTopicValid: Boolean get() = Topics.isValidPrefix(mqttTopic.trim())
    val mqttPortNumber: Int? get() = mqttPort.trim().toIntOrNull()?.takeIf { it in PORTS }

    /** Empty stands for the server of the dashboard; null when what was typed is no address. */
    val haUrlNormalized: String? get() = if (haUrl.isBlank()) "" else DashboardUrl.normalize(haUrl)

    /** The server of a dashboard that is not taken for Home Assistant until somebody enters it there; otherwise "". */
    val haUrlToConfirm: String
        get() = dashboardUrlNormalized.orEmpty().let { dashboard ->
            if (DashboardUrl.homeAssistant(haUrl, dashboard, opened).isEmpty()) DashboardUrl.origin(dashboard) else ""
        }

    val accentColorValid: Boolean get() = accentColor.isBlank() || parseAccent(accentColor) != null
    val backgroundValid: Boolean get() = BackgroundSpec.parse(background) != null
    val restDashboardUrlNormalized: String? get() = DashboardUrl.normalize(restDashboardUrl)
    val idleSecondsNumber: Int? get() = idleSeconds.trim().toIntOrNull()?.takeIf { it in IDLE_SECONDS }
    val photoSecondsNumber: Int? get() = photoSeconds.trim().toIntOrNull()?.takeIf { it in Config.PHOTO_SECONDS }
    val weatherEntityValid: Boolean get() = weatherEntity.isBlank() || Weather.isEntity(weatherEntity.trim())
    val autoBrightnessMinNumber: Int? get() = percent(autoBrightnessMin)
    val autoBrightnessMaxNumber: Int?
        get() = percent(autoBrightnessMax)?.takeIf { it >= (autoBrightnessMinNumber ?: 0) }
    val idleDimSecondsNumber: Int? get() = idleDimSeconds.trim().toIntOrNull()?.takeIf { it in IDLE_SECONDS }
    val idleDimBrightnessNumber: Int? get() = percent(idleDimBrightness)
    val screenTimeoutValid: Boolean
        get() = screenTimeoutSeconds.isBlank() ||
            screenTimeoutSeconds.trim().toIntOrNull()?.let(Config::screenTimeoutValid) == true
    val nightStartTime: LocalTime? get() = NightSchedule.parse(nightStart)
    val nightEndTime: LocalTime? get() = NightSchedule.parse(nightEnd)
    val nightBrightnessNumber: Int? get() = percent(nightBrightness)
    val playerEntityValid: Boolean get() = playerEntity.isBlank() || HaPlayer.isEntity(playerEntity.trim())

    /** The entities Home Assistant is not told about. */
    val hiddenEntities: Set<String> get() = hiddenEntitiesText.split(',').filter { it.isNotEmpty() }.toSet()

    fun showEntity(key: String, shown: Boolean) {
        hiddenEntitiesText = (if (shown) hiddenEntities - key else hiddenEntities + key).joinToString(",")
    }

    /**
     * What the form says now, for everything but the secrets. A field that is not valid at the
     * moment keeps the value of [stored], so a half-typed address in one place never keeps a
     * switch in another from being taken over.
     */
    fun draft(stored: Config): Config {
        val dashboard = dashboardUrlNormalized ?: stored.dashboardUrl
        val brightest = autoBrightnessMaxNumber ?: stored.autoBrightnessMax
        return stored.copy(
            // Connection
            mqttHost = if (mqttHostValid) mqttHost.trim() else stored.mqttHost,
            mqttPort = mqttPortNumber ?: stored.mqttPort,
            mqttTls = mqttTls,
            mqttCertPin = if (mqttTls) mqttCertPin else "",
            mqttUser = mqttUser.trim().take(SetupForm.MAX_USER),
            mqttTopic = if (mqttTopicValid) mqttTopic.trim() else stored.mqttTopic,
            deviceName = deviceName.trim().take(SetupForm.MAX_NAME),
            allowPlain = allowPlain,
            signedOnly = signedOnly,
            remoteConfig = remoteConfig,
            haUrl = when {
                haUrlNormalized == null || haUrl.isBlank() && dashboardUrlNormalized == null -> stored.haUrl
                else -> DashboardUrl.homeAssistant(haUrlNormalized.orEmpty(), dashboard, opened)
            },
            // Home screen
            mode = mode,
            dashboardUrl = dashboard,
            colorTheme = colorTheme,
            accentColor = if (accentColorValid) canonicalAccent(accentColor) else stored.accentColor,
            iconPack = iconPack,
            background = if (backgroundValid) background.trim() else stored.background,
            backgroundDim = backgroundDim.toInt(),
            backgroundBlur = backgroundBlur.toInt(),
            hideStatusBar = hideStatusBar,
            showBattery = showBattery,
            // Rest screen
            restDisplay = restDisplay,
            restDashboardUrl = restDashboardUrlNormalized ?: stored.restDashboardUrl,
            clockStyle = clockStyle,
            clockColor = clockColor,
            forestColor = forestColor,
            photoFolder = photoFolder,
            photoSeconds = photoSecondsNumber ?: stored.photoSeconds,
            photoCaptions = photoCaptions,
            idleSeconds = idleSecondsNumber ?: stored.idleSeconds,
            clockLines = listOf(clockLine1, clockLine2, clockLine3)
                .map { it.trim().take(Config.MAX_CLOCK_LINE) }.dropLastWhile { it.isEmpty() },
            clockShowTitle = clockShowTitle,
            weatherEntity = if (weatherEntityValid) weatherEntity.trim() else stored.weatherEntity,
            // Display
            autoBrightness = autoBrightness,
            // Not above the brightest that is stored with it: while that field still waits for its new value, the old pair stays.
            autoBrightnessMin = autoBrightnessMinNumber?.takeIf { it <= brightest } ?: stored.autoBrightnessMin,
            autoBrightnessMax = brightest,
            proximityWake = proximityWake,
            motionWake = motionWake,
            idleDimSeconds = idleDimSecondsNumber ?: stored.idleDimSeconds,
            idleDimBrightness = idleDimBrightnessNumber ?: stored.idleDimBrightness,
            screenTimeoutSeconds =
                if (screenTimeoutValid) screenTimeoutSeconds.trim().toIntOrNull() else stored.screenTimeoutSeconds,
            nightSchedule = nightSchedule,
            nightStart = nightStartTime?.toString() ?: stored.nightStart,
            nightEnd = nightEndTime?.toString() ?: stored.nightEnd,
            nightBrightness = nightBrightnessNumber ?: stored.nightBrightness,
            nightClockStyle = nightClockStyle,
            nightClockColor = nightClockColor,
            // Lock
            lockEnabled = lockEnabled && hasPattern,
            timersOnLock = timersOnLock,
            homeAfterLock = homeAfterLock,
            assistWhenLocked = assistWhenLocked,
            sipAnswerLocked = sipAnswerLocked,
            lockRemoteUnlock = lockRemoteUnlock,
            // Sound
            assistEnabled = assistEnabled,
            assistWakeWord = assistWakeWord,
            assistWakeWordModel = assistWakeWordModel,
            assistEchoCancel = assistEchoCancel,
            playerAutostart = playerAutostart,
            playerEntity = if (playerEntityValid) playerEntity.trim() else stored.playerEntity,
            timerTone = timerTone,
            // Telephone
            sipEnabled = sipEnabled,
            sipServer = if (sipServerValid) sipServer.trim() else stored.sipServer,
            sipUser = if (sipUserValid) sipUser.trim() else stored.sipUser,
            sipTransport = sipTransport,
            sipCert = if (sipTransport == "tls") sipCert else "",
            sipDoorNumber = sipDoorNumber.trim().take(SetupForm.MAX_DOOR_NUMBER),
            doorCamera = if (doorCameraValid) doorCamera.trim() else stored.doorCamera,
            doorCameraUser = doorCameraUser.trim().take(DoorCameraAddress.MAX_NAME),
            sipDoorButtons = if (sipDoorButtonsValid) filledLines(sipDoorButtons) else stored.sipDoorButtons,
            sipTargets = if (sipTargetsValid) filledLines(sipTargets) else stored.sipTargets,
            sipRemoteCalls = sipRemoteCalls,
            intercomEnabled = intercomEnabled,
            // Device
            appNotifications = appNotifications,
            pauseVideoOnLeave = pauseVideoOnLeave,
            hiddenEntities = hiddenEntities,
            motionEnabled = motionEnabled,
            motionSensitivity = motionSensitivity,
        )
    }
}

private fun percent(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in PERCENT }

/** An address without a path, as broker and telephone system are entered. */
private fun hostLike(text: String): Boolean =
    text.trim().let { host -> host.length <= SetupForm.MAX_HOST && host.none { it.isWhitespace() || it == '/' } }

private fun filledLines(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

/** A colour as it is stored: upper case with a leading `#`, or empty for none. */
private fun canonicalAccent(text: String): String {
    val trimmed = text.trim().uppercase()
    return if (trimmed.isEmpty() || trimmed.startsWith("#")) trimmed else "#$trimmed"
}

/**
 * The form's fields, filled from [config] when the form is first shown. What can be kept is kept
 * over a rotation.
 */
@Composable
internal fun rememberSettingsFormState(config: Config, lock: LockController): SettingsFormState {
    val form = SettingsFormState(
        mode = rememberSaveable { mutableStateOf(config.mode) },
        dashboardUrl = rememberSaveable { mutableStateOf(config.dashboardUrl) },
        deviceName = rememberSaveable { mutableStateOf(config.deviceName) },
        mqttHost = rememberSaveable { mutableStateOf(config.mqttHost) },
        mqttPort = rememberSaveable { mutableStateOf(config.mqttPort.toString()) },
        mqttTls = rememberSaveable { mutableStateOf(config.mqttTls) },
        mqttUser = rememberSaveable { mutableStateOf(config.mqttUser) },
        mqttTopic = rememberSaveable { mutableStateOf(config.mqttTopic) },
        mqttPassword = rememberSaveable { mutableStateOf("") },
        mqttPasswordEdited = rememberSaveable { mutableStateOf(false) },
        assistEnabled = rememberSaveable { mutableStateOf(config.assistEnabled) },
        haUrl = rememberSaveable { mutableStateOf(config.haUrl) },
        // Only the addresses, to tell what is entered in the form from what was there already.
        opened = Config(
            dashboardUrl = rememberSaveable { config.dashboardUrl },
            restDashboardUrl = rememberSaveable { config.restDashboardUrl },
            haUrl = rememberSaveable { config.haUrl },
        ),
        haToken = rememberSaveable { mutableStateOf("") },
        haTokenEdited = rememberSaveable { mutableStateOf(false) },
        assistWakeWord = rememberSaveable { mutableStateOf(config.assistWakeWord) },
        assistWakeWordModel = rememberSaveable { mutableStateOf(config.assistWakeWordModel) },
        assistWhenLocked = rememberSaveable { mutableStateOf(config.assistWhenLocked) },
        assistEchoCancel = rememberSaveable { mutableStateOf(config.assistEchoCancel) },
        playerEntity = rememberSaveable { mutableStateOf(config.playerEntity) },
        motionEnabled = rememberSaveable { mutableStateOf(config.motionEnabled) },
        motionSensitivity = rememberSaveable { mutableStateOf(config.motionSensitivity) },
        motionWake = rememberSaveable { mutableStateOf(config.motionWake) },
        autoBrightness = rememberSaveable { mutableStateOf(config.autoBrightness) },
        autoBrightnessMin = rememberSaveable { mutableStateOf(config.autoBrightnessMin.toString()) },
        autoBrightnessMax = rememberSaveable { mutableStateOf(config.autoBrightnessMax.toString()) },
        proximityWake = rememberSaveable { mutableStateOf(config.proximityWake) },
        clockShowTitle = rememberSaveable { mutableStateOf(config.clockShowTitle) },
        weatherEntity = rememberSaveable { mutableStateOf(config.weatherEntity) },
        hideStatusBar = rememberSaveable { mutableStateOf(config.hideStatusBar) },
        showBattery = rememberSaveable { mutableStateOf(config.showBattery) },
        background = rememberSaveable { mutableStateOf(config.background) },
        backgroundDim = rememberSaveable { mutableStateOf(config.backgroundDim.toFloat()) },
        backgroundBlur = rememberSaveable { mutableStateOf(config.backgroundBlur.toFloat()) },
        allowPlain = rememberSaveable { mutableStateOf(config.allowPlain) },
        signedOnly = rememberSaveable { mutableStateOf(config.signedOnly) },
        remoteConfig = rememberSaveable { mutableStateOf(config.remoteConfig) },
        backgroundImportFailed = rememberSaveable { mutableStateOf(false) },
        showLicenses = rememberSaveable { mutableStateOf(false) },
        clockStyle = rememberSaveable { mutableStateOf(config.clockStyle) },
        clockColor = rememberSaveable { mutableStateOf(config.clockColor) },
        forestColor = rememberSaveable { mutableStateOf(config.forestColor) },
        photoFolder = rememberSaveable { mutableStateOf(config.photoFolder) },
        photoSeconds = rememberSaveable { mutableStateOf(config.photoSeconds.toString()) },
        photoCaptions = rememberSaveable { mutableStateOf(config.photoCaptions) },
        sipEnabled = rememberSaveable { mutableStateOf(config.sipEnabled) },
        sipServer = rememberSaveable { mutableStateOf(config.sipServer) },
        sipUser = rememberSaveable { mutableStateOf(config.sipUser) },
        sipPassword = rememberSaveable { mutableStateOf("") },
        sipTransport = rememberSaveable { mutableStateOf(config.sipTransport) },
        sipCert = rememberSaveable { mutableStateOf(config.sipCert) },
        sipDoorNumber = rememberSaveable { mutableStateOf(config.sipDoorNumber) },
        doorCamera = rememberSaveable { mutableStateOf(config.doorCamera) },
        doorCameraUser = rememberSaveable { mutableStateOf(config.doorCameraUser) },
        doorCameraPassword = rememberSaveable { mutableStateOf("") },
        sipDoorButtons = rememberSaveable { mutableStateOf(config.sipDoorButtons.joinToString("\n")) },
        sipTargets = rememberSaveable { mutableStateOf(config.sipTargets.joinToString("\n")) },
        sipAnswerLocked = rememberSaveable { mutableStateOf(config.sipAnswerLocked) },
        sipRemoteCalls = rememberSaveable { mutableStateOf(config.sipRemoteCalls) },
        intercomEnabled = rememberSaveable { mutableStateOf(config.intercomEnabled) },
        lockRemoteUnlock = rememberSaveable { mutableStateOf(config.lockRemoteUnlock) },
        mqttCertPin = rememberSaveable { mutableStateOf(config.mqttCertPin) },
        colorTheme = rememberSaveable { mutableStateOf(config.colorTheme) },
        accentColor = rememberSaveable { mutableStateOf(config.accentColor) },
        iconPack = rememberSaveable { mutableStateOf(config.iconPack) },
        restDisplay = rememberSaveable { mutableStateOf(config.restDisplay) },
        restDashboardUrl = rememberSaveable { mutableStateOf(config.restDashboardUrl) },
        idleSeconds = rememberSaveable { mutableStateOf(config.idleSeconds.toString()) },
        lockEnabled = rememberSaveable { mutableStateOf(config.lockEnabled) },
        hasPattern = remember { mutableStateOf(lock.hasPattern) },
        showPatternSetup = remember { mutableStateOf(false) },
        hasRecovery = remember { mutableStateOf(lock.hasRecovery) },
        showRecoverySetup = remember { mutableStateOf(false) },
        timerTone = rememberSaveable { mutableStateOf(config.timerTone) },
        timersOnLock = rememberSaveable { mutableStateOf(config.timersOnLock) },
        homeAfterLock = rememberSaveable { mutableStateOf(config.homeAfterLock) },
        appNotifications = rememberSaveable { mutableStateOf(config.appNotifications) },
        pauseVideoOnLeave = rememberSaveable { mutableStateOf(config.pauseVideoOnLeave) },
        playerAutostart = rememberSaveable { mutableStateOf(config.playerAutostart) },
        showTimerTonePicker = remember { mutableStateOf(false) },
        clockLine1 = rememberSaveable { mutableStateOf(config.clockLines.getOrNull(0).orEmpty()) },
        clockLine2 = rememberSaveable { mutableStateOf(config.clockLines.getOrNull(1).orEmpty()) },
        clockLine3 = rememberSaveable { mutableStateOf(config.clockLines.getOrNull(2).orEmpty()) },
        // Kept as one string so it survives a rotation.
        hiddenEntitiesText = rememberSaveable { mutableStateOf(config.hiddenEntities.joinToString(",")) },
        idleDimSeconds = rememberSaveable { mutableStateOf(config.idleDimSeconds.toString()) },
        idleDimBrightness = rememberSaveable { mutableStateOf(config.idleDimBrightness.toString()) },
        nightSchedule = rememberSaveable { mutableStateOf(config.nightSchedule) },
        nightStart = rememberSaveable { mutableStateOf(config.nightStart) },
        nightEnd = rememberSaveable { mutableStateOf(config.nightEnd) },
        nightBrightness = rememberSaveable { mutableStateOf(config.nightBrightness.toString()) },
        nightClockStyle = rememberSaveable { mutableStateOf(config.nightClockStyle) },
        nightClockColor = rememberSaveable { mutableStateOf(config.nightClockColor) },
        screenTimeoutSeconds = rememberSaveable { mutableStateOf(config.screenTimeoutSeconds?.toString().orEmpty()) },
    )
    // The fields are the same ones on every pass. Handing out the first holder lets a section that
    // reads none of the changed fields be left as it is.
    return remember { form }
}
