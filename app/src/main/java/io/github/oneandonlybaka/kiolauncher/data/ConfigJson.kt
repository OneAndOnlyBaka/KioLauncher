// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.alarm.RemoteTone
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.device.NightSchedule
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.weather.Weather
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.math.BigDecimal

/**
 * The remotely readable and settable part of the settings as JSON.
 * Broker credentials and the device id are deliberately not part of it.
 */
object ConfigJson {
    fun encode(config: Config): String = buildJsonObject {
        put("mode", config.mode.id)
        put("dashboard_url", config.dashboardUrl)
        put("device_name", config.deviceName)
        put("background", config.background)
        put("background_dim", config.backgroundDim)
        put("background_blur", config.backgroundBlur)
        put("rest_display", config.restDisplay.id)
        put("rest_dashboard_url", config.restDashboardUrl)
        put("clock_style", config.clockStyle.id)
        put("clock_color", config.clockColor.id)
        put("forest_color", config.forestColor.id)
        put("photo_seconds", config.photoSeconds)
        put("photo_captions", config.photoCaptions)
        put("color_theme", config.colorTheme.id)
        put("accent_color", config.accentColor)
        put("icon_pack", config.iconPack)
        put("idle_seconds", config.idleSeconds)
        putJsonArray("clock_lines") { config.clockLines.forEach { add(JsonPrimitive(it)) } }
        putJsonArray("sip_targets") { config.sipTargets.forEach { add(JsonPrimitive(it)) } }
        put("sip_door_number", config.sipDoorNumber)
        put("sip_door_name", config.sipDoorName)
        put("sip_door_call", config.sipDoorCall)
        put("sip_more_doors", DoorStation.json(config.moreDoors, cameras = false))
        putJsonArray("sip_door_buttons") { config.sipDoorButtons.forEach { add(JsonPrimitive(it)) } }
        putJsonArray("hidden_entities") { config.hiddenEntities.sorted().forEach { add(JsonPrimitive(it)) } }
        put("idle_dim_seconds", config.idleDimSeconds)
        put("screen_timeout_seconds", config.screenTimeoutSeconds)
        put("idle_dim_brightness", config.idleDimBrightness)
        put("night_schedule", config.nightSchedule)
        put("night_start", config.nightStart)
        put("night_end", config.nightEnd)
        put("night_brightness", config.nightBrightness)
        put("night_clock_style", config.nightClockStyle?.id ?: SAME)
        put("night_clock_color", config.nightClockColor?.id ?: SAME)
        put("timer_tone", config.timerTone)
        put("timers_on_lock", config.timersOnLock)
        put("home_after_lock", config.homeAfterLock)
        put("app_notifications", config.appNotifications)
        put("pause_video_on_leave", config.pauseVideoOnLeave)
        put("player_autostart", config.playerAutostart)
        put("assist_enabled", config.assistEnabled)
        put("ha_url", config.haUrl)
        put("assist_pipeline", config.assistPipeline)
        put("assist_device", config.assistDevice)
        put("assist_wake_word", config.assistWakeWord)
        put("assist_wake_word_model", config.assistWakeWordModel.id)
        put("assist_when_locked", config.assistWhenLocked)
        put("assist_echo_cancel", config.assistEchoCancel)
        put("player_entity", config.playerEntity)
        put("motion_enabled", config.motionEnabled)
        put("motion_sensitivity", config.motionSensitivity)
        put("motion_wake", config.motionWake)
        put("auto_brightness", config.autoBrightness)
        put("auto_brightness_min", config.autoBrightnessMin)
        put("auto_brightness_max", config.autoBrightnessMax)
        put("proximity_wake", config.proximityWake)
        put("clock_show_title", config.clockShowTitle)
        put("weather_entity", config.weatherEntity)
        put("hide_status_bar", config.hideStatusBar)
        put("show_battery", config.showBattery)
        putJsonArray("tiles") { config.tiles.forEach { add(JsonPrimitive(it)) } }
    }.toString()

    /** Result of applying a (partial) JSON document: valid keys are applied, the rest reported. */
    data class Result(val config: Config, val errors: List<String>)

    fun apply(current: Config, json: String): Result {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject
            ?: return Result(current, listOf("payload is not a JSON object"))
        var config = current
        val errors = ArrayList<String>()
        for ((key, value) in root) {
            val updated = set(config, key, value)
            if (updated == null) errors += refusal(key, value) else config = updated
        }
        // Judged at the end, so that both ends can move in one message in either order. A range that is stored
        // the wrong way round already comes back as it is: a configuration that was read can be sent again.
        val range = config.autoBrightnessMin to config.autoBrightnessMax
        if (range.first > range.second && range != current.autoBrightnessMin to current.autoBrightnessMax) {
            config = config.copy(autoBrightnessMin = current.autoBrightnessMin, autoBrightnessMax = current.autoBrightnessMax)
            errors += "'auto_brightness_min' must not be above 'auto_brightness_max'"
        }
        return Result(config, errors)
    }

    /**
     * One setting by the same rules, or null for a value that is not taken. For the setup page, which takes its
     * fields one by one and judges what belongs together itself.
     */
    internal fun one(current: Config, key: String, value: JsonElement): Config? = set(current, key, value)

    private fun refusal(key: String, value: JsonElement): String = when (key) {
        in LOCAL_ONLY -> "'$key' can only be set at the tablet or on its setup page"
        in SAME_SERVER if string(value)?.let(DashboardUrl::normalize) != null ->
            "'$key' can only be given another server, user name or password at the tablet or on its setup page"
        in KEYS -> "invalid value for '$key'"
        else -> "unknown key '$key'"
    }

    /**
     * Shown in the JSON but not taken from it. The address of Home Assistant decides where the
     * access token is sent, and the number and codes of the door intercom decide whom the panel
     * calls by itself and what opens the door, and the names to call decide where a touch on a
     * familiar name leads, with the microphone open. So whoever can publish to the broker must not
     * be able to change them.
     */
    private val LOCAL_ONLY = setOf("ha_url", "sip_door_number", "sip_door_name", "sip_door_call", "sip_door_buttons", "sip_more_doors", "sip_targets")

    private val SAME_SERVER = setOf("dashboard_url", "rest_dashboard_url")

    private val KEYS = setOf(
        "mode", "dashboard_url", "device_name", "background", "background_dim", "background_blur", "rest_display",
        "rest_dashboard_url", "clock_style", "clock_color", "forest_color", "photo_seconds", "photo_captions", "idle_dim_seconds", "idle_dim_brightness",
        "screen_timeout_seconds", "night_schedule", "night_start", "night_end", "night_brightness", "night_clock_style",
        "night_clock_color", "idle_seconds", "timer_tone", "assist_enabled", "assist_wake_word",
        "assist_wake_word_model", "assist_when_locked", "assist_echo_cancel", "player_entity", "assist_pipeline", "assist_device", "player_autostart", "timers_on_lock", "home_after_lock", "app_notifications",
        "pause_video_on_leave",
        "clock_lines", "sip_targets", "hidden_entities", "motion_enabled", "motion_sensitivity", "motion_wake",
        "auto_brightness", "auto_brightness_min", "auto_brightness_max", "proximity_wake", "clock_show_title",
        "weather_entity", "color_theme", "accent_color", "icon_pack", "hide_status_bar", "show_battery", "tiles",
    )

    private fun set(config: Config, key: String, value: JsonElement): Config? =
        if (key in LOCAL_ONLY) config.takeIf { isStored(it, key, value) }
        else setPages(config, key, value)
            ?: setLook(config, key, value)
            ?: setClock(config, key, value)
            ?: setBrightnessAndRest(config, key, value)
            ?: setNight(config, key, value)
            ?: setSensors(config, key, value)
            ?: setSound(config, key, value)
            ?: setAssistant(config, key, value)

    /**
     * Sending back what is stored is no change, so a whole configuration read from one tablet
     * can still be published to it.
     */
    private fun isStored(config: Config, key: String, value: JsonElement): Boolean = when (key) {
        "ha_url" -> string(value)?.trim() == config.haUrl
        "sip_door_number" -> string(value)?.trim() == config.sipDoorNumber
        "sip_door_name" -> string(value)?.trim() == config.sipDoorName
        "sip_door_call" -> string(value)?.trim() == config.sipDoorCall
        "sip_more_doors" -> value == DoorStation.json(config.moreDoors, cameras = false)
        "sip_door_buttons" -> lines(value) == config.sipDoorButtons
        "sip_targets" -> lines(value) == config.sipTargets
        else -> false
    }

    private fun setPages(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "mode" -> choice(value, Mode.entries, Mode::id)?.let { config.copy(mode = it) }
        "dashboard_url" -> string(value)?.let(DashboardUrl::normalize)?.takeIf { DashboardUrl.remoteAllowed(it, config, rest = false) }
            ?.let { config.copy(dashboardUrl = it) }
        "rest_display" -> choice(value, RestDisplay.entries, RestDisplay::id)?.let { config.copy(restDisplay = it) }
        "rest_dashboard_url" -> string(value)?.let(DashboardUrl::normalize)?.takeIf { DashboardUrl.remoteAllowed(it, config, rest = true) }
            ?.let { config.copy(restDashboardUrl = it) }
        // What is stored may come back, as with everything else: at the tablet a name can be emptied or made longer.
        "device_name" -> string(value)?.trim()
            ?.takeIf { it == config.deviceName || (it.length in 1..MAX_DEVICE_NAME && it.none(Char::isISOControl)) }
            ?.let { config.copy(deviceName = it) }
        "tiles" -> lines(value)
            ?.takeIf { list -> list.size <= MAX_TILES && list.all { !it.isNullOrEmpty() && (PACKAGE.matches(it) || BuiltIn.of(it) != null) } }
            ?.let { config.copy(tiles = it.filterNotNull().distinct()) }
        "icon_pack" -> string(value)?.trim()?.takeIf { it.isEmpty() || PACKAGE.matches(it) }?.let { config.copy(iconPack = it) }
        "hide_status_bar" -> bool(value)?.let { config.copy(hideStatusBar = it) }
        "show_battery" -> bool(value)?.let { config.copy(showBattery = it) }
        else -> null
    }

    private fun setLook(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "background" -> string(value)?.trim()?.takeIf { BackgroundSpec.parse(it) != null }?.let { config.copy(background = it) }
        "background_dim" -> percent(value)?.let { config.copy(backgroundDim = it) }
        "background_blur" -> int(value)?.takeIf { it in 0..Config.MAX_BLUR }?.let { config.copy(backgroundBlur = it) }
        "color_theme" -> choice(value, ColorTheme.entries, ColorTheme::id)?.let { config.copy(colorTheme = it) }
        "accent_color" -> string(value)?.trim()?.takeIf { it.isEmpty() || ACCENT.matches(it) }?.let { config.copy(accentColor = it.uppercase()) }
        else -> null
    }

    private fun setClock(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "clock_style" -> choice(value, ClockStyle.entries, ClockStyle::id)?.let { config.copy(clockStyle = it) }
        "clock_color" -> choice(value, ClockColor.entries, ClockColor::id)?.let { config.copy(clockColor = it) }
        "forest_color" -> choice(value, ClockColor.entries, ClockColor::id)?.let { config.copy(forestColor = it) }
        "photo_captions" -> bool(value)?.let { config.copy(photoCaptions = it) }
        "photo_seconds" -> int(value)?.takeIf { it in Config.PHOTO_SECONDS }?.let { config.copy(photoSeconds = it) }
        "clock_lines" -> lines(value)
            ?.takeIf { lines -> lines.size <= MAX_CLOCK_LINES && lines.all { it != null && it.length <= Config.MAX_CLOCK_LINE && '\n' !in it } }
            ?.let { config.copy(clockLines = it.filterNotNull()) }
        "clock_show_title" -> bool(value)?.let { config.copy(clockShowTitle = it) }
        "weather_entity" -> string(value)?.trim()?.takeIf { it.isEmpty() || Weather.isEntity(it) }?.let { config.copy(weatherEntity = it) }
        else -> null
    }

    private fun setBrightnessAndRest(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "idle_seconds" -> idleSeconds(value)?.let { config.copy(idleSeconds = it) }
        "idle_dim_seconds" -> idleSeconds(value)?.let { config.copy(idleDimSeconds = it) }
        "idle_dim_brightness" -> percent(value)?.let { config.copy(idleDimBrightness = it) }
        // null hands the display timeout back to Android's own setting.
        "screen_timeout_seconds" -> if (value is JsonNull) config.copy(screenTimeoutSeconds = null)
        else int(value)?.takeIf(Config::screenTimeoutValid)?.let { config.copy(screenTimeoutSeconds = it) }
        "auto_brightness" -> bool(value)?.let { config.copy(autoBrightness = it) }
        "auto_brightness_min" -> percent(value)?.let { config.copy(autoBrightnessMin = it) }
        "auto_brightness_max" -> percent(value)?.let { config.copy(autoBrightnessMax = it) }
        else -> null
    }

    private fun setNight(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "night_schedule" -> bool(value)?.let { config.copy(nightSchedule = it) }
        "night_start" -> string(value)?.let(NightSchedule::parse)?.let { config.copy(nightStart = it.toString()) }
        "night_end" -> string(value)?.let(NightSchedule::parse)?.let { config.copy(nightEnd = it.toString()) }
        "night_brightness" -> percent(value)?.let { config.copy(nightBrightness = it) }
        "night_clock_style" -> sameOr(value, ClockStyle.entries, ClockStyle::id) { config.copy(nightClockStyle = it) }
        "night_clock_color" -> sameOr(value, ClockColor.entries, ClockColor::id) { config.copy(nightClockColor = it) }
        else -> null
    }

    private fun setSensors(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "hidden_entities" -> (value as? JsonArray)?.map { string(it) }
            ?.takeIf { keys -> keys.size <= MAX_HIDDEN_ENTITIES && keys.all { it != null && it.matches(ENTITY_KEY) } }
            ?.let { config.copy(hiddenEntities = it.filterNotNull().toSet()) }
        "motion_enabled" -> bool(value)?.let { config.copy(motionEnabled = it) }
        "motion_sensitivity" -> int(value)?.takeIf { it in MOTION_SENSITIVITIES }?.let { config.copy(motionSensitivity = it) }
        "motion_wake" -> bool(value)?.let { config.copy(motionWake = it) }
        "proximity_wake" -> bool(value)?.let { config.copy(proximityWake = it) }
        else -> null
    }

    private fun setSound(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "timer_tone" -> string(value)?.takeIf { RemoteTone.allowed(it, config.timerTone) }?.let { config.copy(timerTone = it) }
        "timers_on_lock" -> bool(value)?.let { config.copy(timersOnLock = it) }
        "home_after_lock" -> bool(value)?.let { config.copy(homeAfterLock = it) }
        "app_notifications" -> bool(value)?.let { config.copy(appNotifications = it) }
        "pause_video_on_leave" -> bool(value)?.let { config.copy(pauseVideoOnLeave = it) }
        "player_autostart" -> bool(value)?.let { config.copy(playerAutostart = it) }
        "player_entity" -> string(value)?.trim()?.takeIf { it.isEmpty() || PLAYER_ENTITY.matches(it) }?.let { config.copy(playerEntity = it) }
        else -> null
    }

    private fun setAssistant(config: Config, key: String, value: JsonElement): Config? = when (key) {
        "assist_enabled" -> bool(value)?.let { config.copy(assistEnabled = it) }
        "assist_wake_word" -> bool(value)?.let { config.copy(assistWakeWord = it) }
        // Streaming the room to Home Assistant all the time is never chosen over MQTT: with a word
        // of its own the tablet promises that nothing is sent before it was spoken.
        "assist_wake_word_model" -> choice(value, WakeWord.entries, WakeWord::id)
            ?.takeIf { it.onDevice || it == config.assistWakeWordModel }
            ?.let { config.copy(assistWakeWordModel = it) }
        "assist_when_locked" -> bool(value)?.let { config.copy(assistWhenLocked = it) }
        "assist_echo_cancel" -> bool(value)?.let { config.copy(assistEchoCancel = it) }
        "assist_pipeline" -> string(value)?.trim()?.takeIf { it.length <= MAX_PIPELINE_ID }?.let { config.copy(assistPipeline = it) }
        "assist_device" -> string(value)?.takeIf(::isDevice)?.let { config.copy(assistDevice = it) }
        else -> null
    }

    private val PACKAGE = Regex("[A-Za-z0-9_.]{1,255}")
    private val ACCENT = Regex("#[0-9a-fA-F]{6}")
    private val PLAYER_ENTITY = Regex("media_player\\.[a-z0-9_]{1,80}")
    private val ENTITY_KEY = Regex("[a-z0-9_]{1,40}")

    /** Stands for "leave the clock as it is" at night. */
    private const val SAME = "same"
    private const val MAX_DEVICE_NAME = 64

    /** Far more than fit on the home page; without a limit one message could fill the stored settings. */
    private const val MAX_TILES = 200
    private const val MAX_PIPELINE_ID = 64
    private val DEVICE = Regex("[A-Za-z0-9_-]{0,64}")

    /** Whether this can be what Home Assistant calls a device; empty for none. */
    fun isDevice(id: String) = DEVICE.matches(id)
    private const val MAX_CLOCK_LINES = 3

    /** For whoever takes call targets from elsewhere than Home Assistant: the setup page and a backup. */
    const val MAX_CALL_TARGETS = 8
    const val MAX_CALL_TARGET_LENGTH = 100
    private const val MAX_HIDDEN_ENTITIES = 100
    private val MOTION_SENSITIVITIES = 1..3
    private val PERCENT = 0..100

    // Short, and the exponent of three digits at most: no number is worked out at length only to be refused.
    private val NUMBER = Regex("-?[0-9]+(\\.[0-9]+)?([eE][+-]?[0-9]{1,3})?")
    private const val MAX_NUMBER_LENGTH = 40

    private fun bool(value: JsonElement): Boolean? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun string(value: JsonElement): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * A whole number, also as a template on a number helper in Home Assistant writes it: `120.0`, `1.2e2`.
     * Read as it is written, not through a floating-point number, which would round `120.0000000000000000000001` to 120.
     */
    private fun int(value: JsonElement): Int? {
        val text = (value as? JsonPrimitive)?.takeIf { !it.isString }?.content ?: return null
        if (text.length > MAX_NUMBER_LENGTH || !NUMBER.matches(text)) return null
        return runCatching { BigDecimal(text).intValueExact() }.getOrNull()
    }

    private fun percent(value: JsonElement): Int? = int(value)?.takeIf { it in PERCENT }

    private fun idleSeconds(value: JsonElement): Int? = int(value)?.takeIf { it in 0..Config.MAX_IDLE_SECONDS }

    /** The trimmed texts of a list; an entry that is no text is null. Null if [value] is no list. */
    private fun lines(value: JsonElement): List<String?>? = (value as? JsonArray)?.map { string(it)?.trim() }

    /** Like [choice], but "same" is accepted too and handed to [set] as null: the clock stays as it is by day. */
    private fun <T : Any> sameOr(value: JsonElement, entries: List<T>, id: (T) -> String, set: (T?) -> Config): Config? {
        val wanted = string(value) ?: return null
        if (wanted == SAME) return set(null)
        return entries.firstOrNull { id(it) == wanted }?.let(set)
    }

    private fun <T> choice(value: JsonElement, entries: List<T>, id: (T) -> String): T? =
        string(value)?.let { wanted -> entries.firstOrNull { id(it) == wanted } }
}
