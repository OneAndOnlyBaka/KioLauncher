// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.oneandonlybaka.kiolauncher.apps.TileOrder
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * Persistent launcher settings. Single store for changes made on the tablet, on the setup page and over MQTT.
 * The store can be handed in, so that reading and writing are tested without a tablet.
 */
class Settings internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.dataStore)

    val config: Flow<Config> = store.data.map(::read).distinctUntilChanged()

    /**
     * Once, for an installation from before the address of Home Assistant was stored on its own:
     * an empty one used to mean "the server of the dashboard" and is now written down as that.
     * Only once, so that a dashboard address set over MQTT later can never become it.
     */
    // Must not store the device id: an installation counts as new, and asks for signed commands, until it has one.
    suspend fun pinHomeAssistantOnce() {
        store.edit { prefs ->
            if (prefs[KEY_HA_URL_PINNED] != true) {
                prefs[KEY_HA_URL] = prefs[KEY_HA_URL].orEmpty().ifBlank { DashboardUrl.origin(prefs[KEY_DASHBOARD_URL].orEmpty()) }
                prefs[KEY_HA_URL_PINNED] = true
            }
        }
    }

    suspend fun update(transform: (Config) -> Config) {
        store.edit { prefs ->
            val before = read(prefs)
            write(prefs, transform(before).doubtingSignature(before))
        }
    }

    /**
     * An installation from before unencrypted connections had to be allowed goes on with those it has: what
     * it uses then counts as allowed, until the first change writes that down. Nothing that arrives
     * later can allow it, as every change stores the switch as well.
     */
    private fun read(prefs: Preferences): Config {
        val config = stored(prefs)
        return if (KEY_ALLOW_PLAIN in prefs) config else Plaintext.fromBefore(config)
    }

    private fun stored(prefs: Preferences) = Config(
        tiles = TileOrder.decode(prefs[KEY_TILES]),
        mode = Mode.fromId(prefs[KEY_MODE]),
        dashboardUrl = prefs[KEY_DASHBOARD_URL].orEmpty(),
        deviceId = prefs[KEY_DEVICE_ID].orEmpty(),
        deviceName = prefs[KEY_DEVICE_NAME].orEmpty(),
        mqttHost = prefs[KEY_MQTT_HOST].orEmpty(),
        mqttPort = prefs[KEY_MQTT_PORT] ?: DEFAULTS.mqttPort,
        mqttTls = prefs[KEY_MQTT_TLS] ?: DEFAULTS.mqttTls,
        allowPlain = prefs[KEY_ALLOW_PLAIN] ?: DEFAULTS.allowPlain,
        signedOnly = signedOnlyStored(prefs[KEY_SIGNED_ONLY], hasDeviceId = KEY_DEVICE_ID in prefs),
        signatureChecked = prefs[KEY_SIGNATURE_CHECKED] ?: DEFAULTS.signatureChecked,
        mqttUser = prefs[KEY_MQTT_USER].orEmpty(),
        mqttTopic = prefs[KEY_MQTT_TOPIC].orEmpty(),
        background = prefs[KEY_BACKGROUND].orEmpty(),
        backgroundDim = prefs[KEY_BACKGROUND_DIM] ?: DEFAULTS.backgroundDim,
        backgroundBlur = prefs[KEY_BACKGROUND_BLUR] ?: DEFAULTS.backgroundBlur,
        remoteConfig = prefs[KEY_REMOTE_CONFIG] ?: DEFAULTS.remoteConfig,
        lockEnabled = prefs[KEY_LOCK_ENABLED] ?: DEFAULTS.lockEnabled,
        restDisplay = RestDisplay.entries.firstOrNull { it.id == prefs[KEY_REST_DISPLAY] } ?: DEFAULTS.restDisplay,
        restDashboardUrl = prefs[KEY_REST_DASHBOARD_URL].orEmpty(),
        clockStyle = ClockStyle.entries.firstOrNull { it.id == prefs[KEY_CLOCK_STYLE] } ?: DEFAULTS.clockStyle,
        clockColor = ClockColor.entries.firstOrNull { it.id == prefs[KEY_CLOCK_COLOR] } ?: DEFAULTS.clockColor,
        forestColor = ClockColor.entries.firstOrNull { it.id == prefs[KEY_FOREST_COLOR] } ?: DEFAULTS.forestColor,
        photoFolder = prefs[KEY_PHOTO_FOLDER].orEmpty(),
        photoSeconds = prefs[KEY_PHOTO_SECONDS] ?: DEFAULTS.photoSeconds,
        photoCaptions = prefs[KEY_PHOTO_CAPTIONS] ?: DEFAULTS.photoCaptions,
        colorTheme = ColorTheme.entries.firstOrNull { it.id == prefs[KEY_COLOR_THEME] } ?: DEFAULTS.colorTheme,
        accentColor = prefs[KEY_ACCENT_COLOR].orEmpty(),
        iconPack = prefs[KEY_ICON_PACK].orEmpty(),
        idleSeconds = prefs[KEY_IDLE_SECONDS] ?: DEFAULTS.idleSeconds,
        clockLines = prefs[KEY_CLOCK_LINES]?.takeIf { it.isNotEmpty() }?.split('\n').orEmpty(),
        hiddenEntities = prefs[KEY_HIDDEN_ENTITIES].orEmpty(),
        idleDimSeconds = prefs[KEY_IDLE_DIM_SECONDS] ?: DEFAULTS.idleDimSeconds,
        screenTimeoutSeconds = prefs[KEY_SCREEN_TIMEOUT_SECONDS],
        idleDimBrightness = prefs[KEY_IDLE_DIM_BRIGHTNESS] ?: DEFAULTS.idleDimBrightness,
        nightSchedule = prefs[KEY_NIGHT_SCHEDULE] ?: DEFAULTS.nightSchedule,
        nightStart = prefs[KEY_NIGHT_START] ?: DEFAULTS.nightStart,
        nightEnd = prefs[KEY_NIGHT_END] ?: DEFAULTS.nightEnd,
        nightBrightness = prefs[KEY_NIGHT_BRIGHTNESS] ?: DEFAULTS.nightBrightness,
        // Stored as "same", which matches no style or colour: the clock stays as it is by day.
        nightClockStyle = prefs[KEY_NIGHT_CLOCK_STYLE].let { id ->
            if (id == null) DEFAULTS.nightClockStyle else ClockStyle.entries.firstOrNull { it.id == id }
        },
        nightClockColor = prefs[KEY_NIGHT_CLOCK_COLOR].let { id ->
            if (id == null) DEFAULTS.nightClockColor else ClockColor.entries.firstOrNull { it.id == id }
        },
        timerTone = prefs[KEY_TIMER_TONE].orEmpty(),
        timersOnLock = prefs[KEY_TIMERS_ON_LOCK] ?: DEFAULTS.timersOnLock,
        homeAfterLock = prefs[KEY_HOME_AFTER_LOCK] ?: DEFAULTS.homeAfterLock,
        appNotifications = prefs[KEY_APP_NOTIFICATIONS] ?: DEFAULTS.appNotifications,
        pauseVideoOnLeave = prefs[KEY_PAUSE_VIDEO_ON_LEAVE] ?: DEFAULTS.pauseVideoOnLeave,
        playerAutostart = prefs[KEY_PLAYER_AUTOSTART] ?: DEFAULTS.playerAutostart,
        assistEnabled = prefs[KEY_ASSIST_ENABLED] ?: DEFAULTS.assistEnabled,
        sipEnabled = prefs[KEY_SIP_ENABLED] ?: DEFAULTS.sipEnabled,
        sipServer = prefs[KEY_SIP_SERVER].orEmpty(),
        sipUser = prefs[KEY_SIP_USER].orEmpty(),
        sipTransport = prefs[KEY_SIP_TRANSPORT] ?: DEFAULTS.sipTransport,
        sipCert = prefs[KEY_SIP_CERT].orEmpty(),
        sipDoorNumber = prefs[KEY_SIP_DOOR_NUMBER].orEmpty(),
        sipDoorName = prefs[KEY_SIP_DOOR_NAME].orEmpty(),
        sipDoorCall = prefs[KEY_SIP_DOOR_CALL].orEmpty(),
        moreDoors = prefs[KEY_MORE_DOORS]?.let { text -> runCatching { DoorStation.more(Json.parseToJsonElement(text)) }.getOrNull() }.orEmpty(),
        doorCamera = prefs[KEY_DOOR_CAMERA].orEmpty(),
        doorCameraUser = prefs[KEY_DOOR_CAMERA_USER].orEmpty(),
        sipDoorButtons = prefs[KEY_SIP_DOOR_BUTTONS]?.takeIf { it.isNotEmpty() }?.split('\n').orEmpty(),
        sipTargets = prefs[KEY_SIP_TARGETS]?.takeIf { it.isNotEmpty() }?.split('\n').orEmpty(),
        sipAnswerLocked = prefs[KEY_SIP_ANSWER_LOCKED] ?: DEFAULTS.sipAnswerLocked,
        intercomEnabled = prefs[KEY_INTERCOM_ENABLED] ?: DEFAULTS.intercomEnabled,
        sipRemoteCalls = prefs[KEY_SIP_REMOTE_CALLS] ?: DEFAULTS.sipRemoteCalls,
        lockRemoteUnlock = prefs[KEY_LOCK_REMOTE_UNLOCK] ?: DEFAULTS.lockRemoteUnlock,
        mqttCertPin = prefs[KEY_MQTT_CERT_PIN].orEmpty(),
        haUrl = prefs[KEY_HA_URL].orEmpty(),
        assistPipeline = prefs[KEY_ASSIST_PIPELINE].orEmpty(),
        assistDevice = prefs[KEY_ASSIST_DEVICE].orEmpty(),
        assistWakeWord = prefs[KEY_ASSIST_WAKE_WORD] ?: DEFAULTS.assistWakeWord,
        assistWakeWordModel = WakeWord.entries.firstOrNull { it.id == prefs[KEY_ASSIST_WAKE_WORD_MODEL] } ?: DEFAULTS.assistWakeWordModel,
        assistWhenLocked = prefs[KEY_ASSIST_WHEN_LOCKED] ?: DEFAULTS.assistWhenLocked,
        assistEchoCancel = prefs[KEY_ASSIST_ECHO_CANCEL] ?: DEFAULTS.assistEchoCancel,
        playerEntity = prefs[KEY_PLAYER_ENTITY].orEmpty(),
        motionEnabled = prefs[KEY_MOTION_ENABLED] ?: DEFAULTS.motionEnabled,
        motionSensitivity = prefs[KEY_MOTION_SENSITIVITY] ?: DEFAULTS.motionSensitivity,
        motionWake = prefs[KEY_MOTION_WAKE] ?: DEFAULTS.motionWake,
        autoBrightness = prefs[KEY_AUTO_BRIGHTNESS] ?: DEFAULTS.autoBrightness,
        autoBrightnessMin = prefs[KEY_AUTO_BRIGHTNESS_MIN] ?: DEFAULTS.autoBrightnessMin,
        autoBrightnessMax = prefs[KEY_AUTO_BRIGHTNESS_MAX] ?: DEFAULTS.autoBrightnessMax,
        proximityWake = prefs[KEY_PROXIMITY_WAKE] ?: DEFAULTS.proximityWake,
        clockShowTitle = prefs[KEY_CLOCK_SHOW_TITLE] ?: DEFAULTS.clockShowTitle,
        weatherEntity = prefs[KEY_WEATHER_ENTITY].orEmpty(),
        hideStatusBar = prefs[KEY_HIDE_STATUS_BAR] ?: DEFAULTS.hideStatusBar,
        showBattery = prefs[KEY_SHOW_BATTERY] ?: DEFAULTS.showBattery,
    )

    private fun write(prefs: MutablePreferences, config: Config) {
        prefs[KEY_TILES] = TileOrder.encode(config.tiles)
        prefs[KEY_MODE] = config.mode.id
        prefs[KEY_DASHBOARD_URL] = config.dashboardUrl
        prefs[KEY_DEVICE_ID] = config.deviceId
        prefs[KEY_DEVICE_NAME] = config.deviceName
        prefs[KEY_MQTT_HOST] = config.mqttHost
        prefs[KEY_MQTT_PORT] = config.mqttPort
        prefs[KEY_MQTT_TLS] = config.mqttTls
        prefs[KEY_ALLOW_PLAIN] = config.allowPlain
        prefs[KEY_SIGNED_ONLY] = config.signedOnly
        prefs[KEY_SIGNATURE_CHECKED] = config.signatureChecked
        prefs[KEY_MQTT_USER] = config.mqttUser
        prefs[KEY_MQTT_TOPIC] = config.mqttTopic
        prefs[KEY_BACKGROUND] = config.background
        prefs[KEY_BACKGROUND_DIM] = config.backgroundDim
        prefs[KEY_BACKGROUND_BLUR] = config.backgroundBlur
        prefs[KEY_REMOTE_CONFIG] = config.remoteConfig
        prefs[KEY_LOCK_ENABLED] = config.lockEnabled
        prefs[KEY_REST_DISPLAY] = config.restDisplay.id
        prefs[KEY_REST_DASHBOARD_URL] = config.restDashboardUrl
        prefs[KEY_CLOCK_STYLE] = config.clockStyle.id
        prefs[KEY_CLOCK_COLOR] = config.clockColor.id
        prefs[KEY_FOREST_COLOR] = config.forestColor.id
        prefs[KEY_PHOTO_FOLDER] = config.photoFolder
        prefs[KEY_PHOTO_SECONDS] = config.photoSeconds
        prefs[KEY_PHOTO_CAPTIONS] = config.photoCaptions
        prefs[KEY_COLOR_THEME] = config.colorTheme.id
        prefs[KEY_ACCENT_COLOR] = config.accentColor
        prefs[KEY_ICON_PACK] = config.iconPack
        prefs[KEY_IDLE_SECONDS] = config.idleSeconds
        prefs[KEY_CLOCK_LINES] = config.clockLines.joinToString("\n")
        prefs[KEY_HIDDEN_ENTITIES] = config.hiddenEntities
        prefs[KEY_IDLE_DIM_SECONDS] = config.idleDimSeconds
        if (config.screenTimeoutSeconds != null) prefs[KEY_SCREEN_TIMEOUT_SECONDS] = config.screenTimeoutSeconds
        else prefs.remove(KEY_SCREEN_TIMEOUT_SECONDS)
        prefs[KEY_IDLE_DIM_BRIGHTNESS] = config.idleDimBrightness
        prefs[KEY_NIGHT_SCHEDULE] = config.nightSchedule
        prefs[KEY_NIGHT_START] = config.nightStart
        prefs[KEY_NIGHT_END] = config.nightEnd
        prefs[KEY_NIGHT_BRIGHTNESS] = config.nightBrightness
        prefs[KEY_NIGHT_CLOCK_STYLE] = config.nightClockStyle?.id ?: SAME
        prefs[KEY_NIGHT_CLOCK_COLOR] = config.nightClockColor?.id ?: SAME
        prefs[KEY_TIMER_TONE] = config.timerTone
        prefs[KEY_TIMERS_ON_LOCK] = config.timersOnLock
        prefs[KEY_HOME_AFTER_LOCK] = config.homeAfterLock
        prefs[KEY_APP_NOTIFICATIONS] = config.appNotifications
        prefs[KEY_PAUSE_VIDEO_ON_LEAVE] = config.pauseVideoOnLeave
        prefs[KEY_PLAYER_AUTOSTART] = config.playerAutostart
        prefs[KEY_ASSIST_ENABLED] = config.assistEnabled
        prefs[KEY_SIP_ENABLED] = config.sipEnabled
        prefs[KEY_SIP_SERVER] = config.sipServer
        prefs[KEY_SIP_USER] = config.sipUser
        prefs[KEY_SIP_TRANSPORT] = config.sipTransport
        prefs[KEY_SIP_CERT] = config.sipCert
        prefs[KEY_SIP_DOOR_NUMBER] = config.sipDoorNumber
        prefs[KEY_SIP_DOOR_NAME] = config.sipDoorName
        prefs[KEY_SIP_DOOR_CALL] = config.sipDoorCall
        prefs[KEY_MORE_DOORS] = DoorStation.json(config.moreDoors, cameras = true).toString()
        prefs[KEY_DOOR_CAMERA] = config.doorCamera
        prefs[KEY_DOOR_CAMERA_USER] = config.doorCameraUser
        prefs[KEY_SIP_DOOR_BUTTONS] = config.sipDoorButtons.joinToString("\n")
        prefs[KEY_SIP_TARGETS] = config.sipTargets.joinToString("\n")
        prefs[KEY_SIP_ANSWER_LOCKED] = config.sipAnswerLocked
        prefs[KEY_INTERCOM_ENABLED] = config.intercomEnabled
        prefs[KEY_SIP_REMOTE_CALLS] = config.sipRemoteCalls
        prefs[KEY_LOCK_REMOTE_UNLOCK] = config.lockRemoteUnlock
        prefs[KEY_MQTT_CERT_PIN] = config.mqttCertPin
        prefs[KEY_HA_URL] = config.haUrl
        prefs[KEY_ASSIST_PIPELINE] = config.assistPipeline
        prefs[KEY_ASSIST_DEVICE] = config.assistDevice
        prefs[KEY_ASSIST_WAKE_WORD] = config.assistWakeWord
        prefs[KEY_ASSIST_WAKE_WORD_MODEL] = config.assistWakeWordModel.id
        prefs[KEY_ASSIST_WHEN_LOCKED] = config.assistWhenLocked
        prefs[KEY_ASSIST_ECHO_CANCEL] = config.assistEchoCancel
        prefs[KEY_PLAYER_ENTITY] = config.playerEntity
        prefs[KEY_MOTION_ENABLED] = config.motionEnabled
        prefs[KEY_MOTION_SENSITIVITY] = config.motionSensitivity
        prefs[KEY_MOTION_WAKE] = config.motionWake
        prefs[KEY_AUTO_BRIGHTNESS] = config.autoBrightness
        prefs[KEY_AUTO_BRIGHTNESS_MIN] = config.autoBrightnessMin
        prefs[KEY_AUTO_BRIGHTNESS_MAX] = config.autoBrightnessMax
        prefs[KEY_PROXIMITY_WAKE] = config.proximityWake
        prefs[KEY_CLOCK_SHOW_TITLE] = config.clockShowTitle
        prefs[KEY_WEATHER_ENTITY] = config.weatherEntity
        prefs[KEY_HIDE_STATUS_BAR] = config.hideStatusBar
        prefs[KEY_SHOW_BATTERY] = config.showBattery
    }

    private companion object {
        /** What a setting is while nothing is stored for it. */
        val DEFAULTS = Config()

        val KEY_TILES = stringPreferencesKey("tiles")
        val KEY_MODE = stringPreferencesKey("mode")
        val KEY_DASHBOARD_URL = stringPreferencesKey("dashboard_url")
        val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        val KEY_DEVICE_NAME = stringPreferencesKey("device_name")
        val KEY_MQTT_HOST = stringPreferencesKey("mqtt_host")
        val KEY_MQTT_PORT = intPreferencesKey("mqtt_port")
        val KEY_MQTT_TLS = booleanPreferencesKey("mqtt_tls")
        val KEY_ALLOW_PLAIN = booleanPreferencesKey("allow_plain")
        val KEY_SIGNED_ONLY = booleanPreferencesKey("signed_only")
        val KEY_SIGNATURE_CHECKED = booleanPreferencesKey("signature_checked")
        val KEY_MQTT_USER = stringPreferencesKey("mqtt_user")
        val KEY_MQTT_TOPIC = stringPreferencesKey("mqtt_topic")
        val KEY_BACKGROUND = stringPreferencesKey("background")
        val KEY_BACKGROUND_DIM = intPreferencesKey("background_dim")
        val KEY_BACKGROUND_BLUR = intPreferencesKey("background_blur")
        val KEY_REMOTE_CONFIG = booleanPreferencesKey("remote_config")
        val KEY_LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        val KEY_REST_DISPLAY = stringPreferencesKey("rest_display")
        val KEY_REST_DASHBOARD_URL = stringPreferencesKey("rest_dashboard_url")
        val KEY_CLOCK_STYLE = stringPreferencesKey("clock_style")
        val KEY_CLOCK_COLOR = stringPreferencesKey("clock_color")
        val KEY_FOREST_COLOR = stringPreferencesKey("forest_color")
        val KEY_PHOTO_FOLDER = stringPreferencesKey("photo_folder")
        val KEY_PHOTO_SECONDS = intPreferencesKey("photo_seconds")
        val KEY_PHOTO_CAPTIONS = booleanPreferencesKey("photo_captions")
        val KEY_SIP_ENABLED = booleanPreferencesKey("sip_enabled")
        val KEY_SIP_SERVER = stringPreferencesKey("sip_server")
        val KEY_SIP_USER = stringPreferencesKey("sip_user")
        val KEY_SIP_TRANSPORT = stringPreferencesKey("sip_transport")
        val KEY_SIP_CERT = stringPreferencesKey("sip_cert")
        val KEY_SIP_DOOR_NUMBER = stringPreferencesKey("sip_door_number")
        val KEY_SIP_DOOR_NAME = stringPreferencesKey("sip_door_name")
        val KEY_SIP_DOOR_CALL = stringPreferencesKey("sip_door_call")
        val KEY_MORE_DOORS = stringPreferencesKey("more_doors")
        val KEY_DOOR_CAMERA = stringPreferencesKey("door_camera")
        val KEY_DOOR_CAMERA_USER = stringPreferencesKey("door_camera_user")
        val KEY_SIP_DOOR_BUTTONS = stringPreferencesKey("sip_door_buttons")
        val KEY_SIP_TARGETS = stringPreferencesKey("sip_targets")
        val KEY_SIP_ANSWER_LOCKED = booleanPreferencesKey("sip_answer_locked")
        val KEY_INTERCOM_ENABLED = booleanPreferencesKey("intercom_enabled")
        val KEY_SIP_REMOTE_CALLS = booleanPreferencesKey("sip_remote_calls")
        val KEY_LOCK_REMOTE_UNLOCK = booleanPreferencesKey("lock_remote_unlock")
        val KEY_MQTT_CERT_PIN = stringPreferencesKey("mqtt_cert_pin")
        val KEY_IDLE_SECONDS = intPreferencesKey("idle_seconds")
        val KEY_CLOCK_LINES = stringPreferencesKey("clock_lines")
        val KEY_HIDDEN_ENTITIES = stringSetPreferencesKey("hidden_entities")
        val KEY_IDLE_DIM_SECONDS = intPreferencesKey("idle_dim_seconds")
        val KEY_SCREEN_TIMEOUT_SECONDS = intPreferencesKey("screen_timeout_seconds")
        val KEY_IDLE_DIM_BRIGHTNESS = intPreferencesKey("idle_dim_brightness")
        val KEY_NIGHT_SCHEDULE = booleanPreferencesKey("night_schedule")
        val KEY_NIGHT_START = stringPreferencesKey("night_start")
        val KEY_NIGHT_END = stringPreferencesKey("night_end")
        val KEY_NIGHT_BRIGHTNESS = intPreferencesKey("night_brightness")
        val KEY_NIGHT_CLOCK_STYLE = stringPreferencesKey("night_clock_style")
        val KEY_NIGHT_CLOCK_COLOR = stringPreferencesKey("night_clock_color")

        /** Stored for "leave the clock as it is"; matches no style or colour. */
        const val SAME = "same"
        val KEY_TIMER_TONE = stringPreferencesKey("timer_tone")
        val KEY_TIMERS_ON_LOCK = booleanPreferencesKey("timers_on_lock")
        val KEY_HOME_AFTER_LOCK = booleanPreferencesKey("home_after_lock")
        val KEY_APP_NOTIFICATIONS = booleanPreferencesKey("app_notifications")
        val KEY_PAUSE_VIDEO_ON_LEAVE = booleanPreferencesKey("pause_video_on_leave")
        val KEY_PLAYER_AUTOSTART = booleanPreferencesKey("player_autostart")
        val KEY_ASSIST_ENABLED = booleanPreferencesKey("assist_enabled")
        val KEY_HA_URL = stringPreferencesKey("ha_url")
        val KEY_HA_URL_PINNED = booleanPreferencesKey("ha_url_pinned")
        val KEY_ASSIST_PIPELINE = stringPreferencesKey("assist_pipeline")
        val KEY_ASSIST_DEVICE = stringPreferencesKey("assist_device")
        val KEY_ASSIST_WAKE_WORD = booleanPreferencesKey("assist_wake_word")
        val KEY_ASSIST_WAKE_WORD_MODEL = stringPreferencesKey("assist_wake_word_model")
        val KEY_ASSIST_WHEN_LOCKED = booleanPreferencesKey("assist_when_locked")
        val KEY_ASSIST_ECHO_CANCEL = booleanPreferencesKey("assist_echo_cancel")
        val KEY_PLAYER_ENTITY = stringPreferencesKey("player_entity")
        val KEY_MOTION_ENABLED = booleanPreferencesKey("motion_enabled")
        val KEY_MOTION_SENSITIVITY = intPreferencesKey("motion_sensitivity")
        val KEY_MOTION_WAKE = booleanPreferencesKey("motion_wake")
        val KEY_AUTO_BRIGHTNESS = booleanPreferencesKey("auto_brightness")
        val KEY_AUTO_BRIGHTNESS_MIN = intPreferencesKey("auto_brightness_min")
        val KEY_AUTO_BRIGHTNESS_MAX = intPreferencesKey("auto_brightness_max")
        val KEY_PROXIMITY_WAKE = booleanPreferencesKey("proximity_wake")
        val KEY_CLOCK_SHOW_TITLE = booleanPreferencesKey("clock_show_title")
        val KEY_WEATHER_ENTITY = stringPreferencesKey("weather_entity")
        val KEY_COLOR_THEME = stringPreferencesKey("color_theme")
        val KEY_ACCENT_COLOR = stringPreferencesKey("accent_color")
        val KEY_ICON_PACK = stringPreferencesKey("icon_pack")
        val KEY_HIDE_STATUS_BAR = booleanPreferencesKey("hide_status_bar")
        val KEY_SHOW_BATTERY = booleanPreferencesKey("show_battery")
    }
}

/**
 * Home Assistant finds the key by the beginning of the tablet's topics. When that changes, it has to show anew that it
 * can sign and check, or the entities that believe the tablet's signature only would stand still.
 */
internal fun Config.doubtingSignature(before: Config): Config =
    if (deviceId == before.deviceId && mqttTopic == before.mqttTopic) this else copy(signatureChecked = false)

/**
 * Whether only signed commands are taken, from what is stored. An installation from before there were signatures has
 * a device id but no switch, and goes on taking unsigned commands until somebody sets signatures up; a new one has
 * stored nothing at all yet, and asks for them. The device id and the switch are always written together.
 */
internal fun signedOnlyStored(stored: Boolean?, hasDeviceId: Boolean): Boolean = stored ?: !hasDeviceId
